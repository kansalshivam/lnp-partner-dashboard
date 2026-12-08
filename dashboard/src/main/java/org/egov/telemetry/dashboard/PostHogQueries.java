package org.egov.telemetry.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Runs HogQL through PostHog's query API with the personal API key (query read) and holds every answer in memory.
 *
 * <p>Pages are served from the answers held here: a page visit asks PostHog nothing once an answer is held. Each answer
 * is refreshed in the background (DASHBOARD_REFRESH_MINUTES; DASHBOARD_LIVE_REFRESH_MINUTES for the minute-level health
 * figures) for as long as someone asked for it in the last DASHBOARD_KEEP_WARM_HOURS. If PostHog refuses or fails, the
 * last good answer stays and is served, with the time it was read ({@link Result#asOf()}); only a question never
 * answered before shows an error.
 *
 * <p>PostHog gives personal API keys an hourly read budget per project (posthog.com/docs/api/queries). Every answer's
 * {@code X-PostHog-Query-Budget-Remaining-Bytes} is read; below DASHBOARD_BUDGET_FLOOR_MB the background refresh waits
 * (held answers are served) until the budget has refilled. A refusal's own reason (error_code, error_message) is logged.
 *
 * <p>PostHog also limits the number of requests to its query API (2400 per hour, posthog.com/docs/api/queries). A query
 * is asked in blocking mode, so it is normally one request; only a query PostHog has not finished when it answers is
 * polled. The background refresh sends at most DASHBOARD_POSTHOG_REQUESTS_PER_HOUR requests in any hour (oldest
 * answers first; the rest wait and are served from memory). When PostHog throttles for longer than a minute, nothing is
 * sent until the time it gave has passed (asking again only extends it).
 *
 * <p>At most DASHBOARD_POSTHOG_CONCURRENCY queries run at once (the background refresh leaves one of them for pages),
 * identical requests arriving together share one query, and a short per-minute throttle is waited out.
 */
@Component
public class PostHogQueries {

    private static final Logger log = LoggerFactory.getLogger(PostHogQueries.class);
    static final String BUDGET_HEADER = "X-PostHog-Query-Budget-Remaining-Bytes";

    /** Plain lists (not Jackson nodes), so the web layer serialises them whatever JSON library it uses. */
    public record Result(List<Object> columns, List<Object> rows, boolean cached, long asOf) {
    }

    /** PostHog refused for its limits and no earlier answer is held; {@code retryAfterSeconds} as PostHog said. */
    public static class Throttled extends IllegalStateException {
        public final long retryAfterSeconds;

        Throttled(String m, long retryAfterSeconds) {
            super(m);
            this.retryAfterSeconds = retryAfterSeconds;
        }
    }

    private record Entry(Result result, long at) {
    }

    /** A question someone asked: its query, how often it is refreshed, and when it was last asked. */
    private static final class Job {
        final String sql;
        final long refreshMs;
        volatile long lastAsked;
        volatile boolean refreshing;

        Job(String sql, long refreshMs, long lastAsked) {
            this.sql = sql;
            this.refreshMs = refreshMs;
            this.lastAsked = lastAsked;
        }
    }

    private final DashboardSettings s;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final Map<String, Entry> held = new ConcurrentHashMap<>();
    private final Map<String, Job> jobs = new ConcurrentHashMap<>();
    private final Map<String, CompletableFuture<Result>> running = new ConcurrentHashMap<>();
    private final Semaphore slots;
    private final Semaphore backgroundSlots;
    /** Pages are limited only by {@link #slots}; this lane never blocks. */
    private final Semaphore pageLane = new Semaphore(Integer.MAX_VALUE);
    private final AtomicLong budgetLeft = new AtomicLong(-1);
    private final AtomicLong lastCycleAt = new AtomicLong(0);
    private volatile String lastFailure = "";
    /** When each request of the last hour was sent (pages and background). */
    private final java.util.ArrayDeque<Long> sent = new java.util.ArrayDeque<>();
    /** PostHog said not to ask again before this time (a throttle of more than a minute). */
    private volatile long throttledUntil = 0;
    private final ExecutorService refreshPool;
    private final ScheduledExecutorService ticker;
    private volatile boolean budgetLowLogged;

    @Autowired // the constructor Spring uses (the other one is for tests)
    public PostHogQueries(DashboardSettings s) {
        this(s, true);
    }

    /** {@code background = false} in tests: refresh cycles run only when {@link #refreshDue()} is called. */
    PostHogQueries(DashboardSettings s, boolean background) {
        this.s = s;
        int conc = Math.max(1, s.posthogConcurrency);
        this.slots = new Semaphore(conc, true);
        this.backgroundSlots = new Semaphore(Math.max(1, conc - 1), true);
        this.refreshPool = Executors.newFixedThreadPool(Math.max(1, conc - 1), r -> {
            Thread t = new Thread(r, "posthog-refresh");
            t.setDaemon(true);
            return t;
        });
        this.ticker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "posthog-refresh-ticker");
            t.setDaemon(true);
            return t;
        });
        if (background) {
            ticker.scheduleWithFixedDelay(() -> {
                try {
                    refreshDue();
                } catch (RuntimeException e) {
                    log.warn("background refresh cycle failed: {}", e.toString());
                }
            }, 30, 30, TimeUnit.SECONDS);
        }
    }

    @PreDestroy
    void stop() {
        ticker.shutdownNow();
        refreshPool.shutdownNow();
    }

    /** As {@link #run(String, String, int)} with the ordinary refresh interval. */
    public Result run(String cacheKey, String hogql) throws Exception {
        return run(cacheKey, hogql, s.refreshMinutes);
    }

    /**
     * The answer to {@code hogql}: the one held, else asked of PostHog now. From then on the answer is refreshed in the
     * background every {@code refreshMinutes} while people keep asking for it.
     */
    public Result run(String cacheKey, String hogql, int refreshMinutes) throws Exception {
        long now = System.currentTimeMillis();
        jobs.compute(cacheKey, (k, j) -> {
            if (j == null || !j.sql.equals(hogql)) {
                return new Job(hogql, Math.max(0, refreshMinutes) * 60_000L, now); // settings require > 0; tests use 0
            }
            j.lastAsked = now;
            return j;
        });
        Entry e = held.get(cacheKey);
        if (e != null) {
            return new Result(e.result().columns(), e.result().rows(), true, e.result().asOf());
        }
        return fetchShared(cacheKey, hogql, false, pageLane);
    }

    /**
     * One background cycle: re-asks PostHog every held answer that is due and still wanted, unless the read budget is
     * below the floor. Answers nobody asked for in DASHBOARD_KEEP_WARM_HOURS stop refreshing; after seven times that
     * they are dropped. Returns the number of refreshes started.
     */
    int refreshDue() {
        long now = System.currentTimeMillis();
        long keepWarm = Math.max(1, s.keepWarmHours) * 3_600_000L;
        jobs.entrySet().removeIf(en -> {
            if (now - en.getValue().lastAsked > 7 * keepWarm) {
                held.remove(en.getKey());
                return true;
            }
            return false;
        });
        if (budgetLow()) {
            if (!budgetLowLogged) {
                log.warn("PostHog read budget low ({} MB left, floor {} MB): background refresh paused, held answers served",
                        budgetLeft.get() / 1_000_000, s.budgetFloorMb);
                budgetLowLogged = true;
            }
            return 0;
        }
        budgetLowLogged = false;
        if (now < throttledUntil) {
            return 0;
        }
        List<Map.Entry<String, Job>> due = new ArrayList<>();
        for (Map.Entry<String, Job> en : jobs.entrySet()) {
            Job j = en.getValue();
            Entry e = held.get(en.getKey());
            if (j.refreshing || now - j.lastAsked > keepWarm || e == null || now - e.at() < j.refreshMs) {
                continue;
            }
            due.add(en);
        }
        // Oldest first, so a pause (budget, restart) catches up fairly.
        due.sort((a, b) -> Long.compare(held.get(a.getKey()).at(), held.get(b.getKey()).at()));
        for (Map.Entry<String, Job> en : due) {
            Job j = en.getValue();
            j.refreshing = true;
            refreshPool.submit(() -> {
                try {
                    fetchShared(en.getKey(), j.sql, true, backgroundSlots);
                } catch (Exception ex) {
                    log.warn("PostHog refresh of {} failed, keeping the answer from {} s ago: {}", en.getKey(),
                            (System.currentTimeMillis() - held.get(en.getKey()).at()) / 1000, ex.getMessage());
                } finally {
                    j.refreshing = false;
                }
            });
        }
        lastCycleAt.set(now);
        return due.size();
    }

    /** Waits until no background refresh is running (tests). */
    boolean awaitIdle(long timeoutMs) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            if (jobs.values().stream().noneMatch(j -> j.refreshing)) {
                return true;
            }
            Thread.sleep(20);
        }
        return false;
    }

    /** What the service knows of PostHog's read budget and its own answers (for the status endpoint and tests). */
    public Map<String, Object> status() {
        long oldest = held.values().stream().mapToLong(Entry::at).min().orElse(0);
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("heldAnswers", held.size());
        m.put("budgetRemainingBytes", budgetLeft.get());
        m.put("budgetFloorBytes", s.budgetFloorMb * 1_000_000L);
        m.put("budgetLow", budgetLow());
        m.put("requestsLastHour", requestsLastHour());
        m.put("requestsPerHourForRefresh", s.posthogRequestsPerHour);
        m.put("throttledUntil", throttledUntil);
        m.put("oldestAnswerAt", oldest);
        m.put("lastRefreshCycleAt", lastCycleAt.get());
        m.put("lastFailure", lastFailure);
        return m;
    }

    boolean budgetLow() {
        long left = budgetLeft.get();
        return left >= 0 && left < s.budgetFloorMb * 1_000_000L;
    }

    /** Runs the query once even when several callers want it at the same moment; keeps a good answer, never a failure. */
    private Result fetchShared(String cacheKey, String hogql, boolean force, Semaphore lane) throws Exception {
        CompletableFuture<Result> mine = new CompletableFuture<>();
        CompletableFuture<Result> shared = running.putIfAbsent(cacheKey, mine);
        if (shared != null) {
            return await(shared);
        }
        try {
            Result r = fetch(cacheKey, hogql, force, lane);
            held.put(cacheKey, new Entry(r, r.asOf()));
            mine.complete(r);
        } catch (Exception ex) {
            lastFailure = cacheKey + ": " + ex.getMessage();
            Entry e = held.get(cacheKey);
            if (e != null) {
                log.warn("PostHog did not answer {} ({}); serving the answer held from {} s ago", cacheKey, ex.getMessage(),
                        (System.currentTimeMillis() - e.at()) / 1000);
                mine.complete(new Result(e.result().columns(), e.result().rows(), true, e.result().asOf()));
            } else {
                log.warn("PostHog did not answer {} and no earlier answer is held: {}", cacheKey, ex.getMessage());
                mine.completeExceptionally(ex);
            }
        } finally {
            running.remove(cacheKey, mine);
        }
        return await(mine);
    }

    private static Result await(CompletableFuture<Result> f) throws Exception {
        try {
            return f.get();
        } catch (ExecutionException ex) {
            throw ex.getCause() instanceof Exception c ? c : ex;
        }
    }

    private Result fetch(String cacheKey, String hogql, boolean force, Semaphore lane) throws Exception {
        lane.acquire();
        try {
            slots.acquire();
            try {
                return fetchNow(cacheKey, hogql, force, lane != pageLane);
            } finally {
                slots.release();
            }
        } finally {
            lane.release();
        }
    }

    private Result fetchNow(String cacheKey, String hogql, boolean force, boolean background) throws Exception {
        ObjectNode body = json.createObjectNode();
        body.putObject("query").put("kind", "HogQLQuery").put("query", hogql);
        body.put("name", "dashboard:" + cacheKey);
        // Blocking: the answer comes back in this one request (polls count against PostHog's request limit). A background
        // refresh wants the newest data, not PostHog's cached answer.
        body.put("refresh", force ? "force_blocking" : "blocking");
        String base = s.posthogHost.replaceAll("/+$", "") + "/api/projects/" + s.posthogProjectId + "/query/";
        JsonNode start = json.readTree(send(HttpRequest.newBuilder(URI.create(base))
                .POST(HttpRequest.BodyPublishers.ofString(body.toString())), background));
        // A result PostHog already holds comes back finished, as the result itself with "query_status": null.
        if (start.has("columns") && start.has("results") && !start.path("query_status").isObject()) {
            return toResult(start);
        }
        JsonNode status = start.has("query_status") ? start.path("query_status") : start;
        // The id from the start answer: polling "query//" would hit PostHog's query list, which refuses personal API keys.
        String id = status.path("id").asText("");
        long deadline = System.currentTimeMillis() + s.queryWaitSeconds * 1000L;
        long wait = 1000;
        while (!status.path("complete").asBoolean(false)) {
            if (id.isEmpty()) {
                throw new IllegalStateException("PostHog query started without an id to follow");
            }
            if (System.currentTimeMillis() > deadline) {
                throw new IllegalStateException("PostHog query not finished after " + s.queryWaitSeconds + " s");
            }
            Thread.sleep(wait);
            wait = Math.min(wait + 1000, 5000); // fewer polls for long queries: polls count against the limits
            JsonNode poll = json.readTree(send(HttpRequest.newBuilder(URI.create(base + id + "/")).GET(), background));
            status = poll.has("query_status") ? poll.path("query_status") : poll;
        }
        if (status.path("error").asBoolean(false)) {
            throw new IllegalStateException("PostHog query failed: " + reason(status));
        }
        return toResult(status.path("results"));
    }

    private Result toResult(JsonNode out) {
        return new Result(json.convertValue(out.path("columns"), List.class),
                json.convertValue(out.path("results"), List.class), false, System.currentTimeMillis());
    }

    private String send(HttpRequest.Builder b, boolean background) throws Exception {
        HttpRequest req = b.timeout(Duration.ofSeconds(Math.max(60, s.queryWaitSeconds)))
                .header("Authorization", "Bearer " + s.posthogKey)
                .header("Content-Type", "application/json").build();
        HttpResponse<String> r = null;
        long giveUp = System.currentTimeMillis() + s.queryWaitSeconds * 1000L;
        for (int attempt = 0; ; attempt++) {
            long wait = throttledUntil - System.currentTimeMillis();
            if (wait > 0) {
                throw new Throttled("PostHog asked to wait " + (wait / 1000 + 1) + " s more before the next query", wait / 1000 + 1);
            }
            if (background) {
                pace();
            }
            noteSent();
            r = http.send(req, HttpResponse.BodyHandlers.ofString());
            noteBudget(r.headers());
            if (r.statusCode() == 429) {
                // PostHog's per-minute limit asks for seconds ("available in 2 seconds", seen 31 Oct): wait it out within
                // DASHBOARD_QUERY_WAIT_SECONDS. The hourly limits (minutes) are not waited for.
                long after = r.headers().firstValueAsLong("Retry-After").orElse(60);
                long sleep = 1000L * Math.max(1, after) + 250L * attempt;
                if (after > 60) {
                    throttledUntil = System.currentTimeMillis() + 1000L * after;
                    log.warn("PostHog throttled this key for {} s ({}): no query is sent until then, held answers are served",
                            after, detailOf(r.body()));
                    break;
                }
                if (System.currentTimeMillis() + sleep > giveUp) {
                    break;
                }
                Thread.sleep(sleep);
                continue;
            }
            if ((r.statusCode() != 503 && r.statusCode() != 504) || attempt >= 2) {
                break;
            }
            Thread.sleep(2000L * (attempt + 1));
        }
        if (r.statusCode() == 429) {
            long after = r.headers().firstValueAsLong("Retry-After").orElse(60);
            throw new Throttled("PostHog throttled the query: " + detailOf(r.body()), after);
        }
        if (r.statusCode() / 100 != 2) {
            throw new IllegalStateException("PostHog query failed: HTTP " + r.statusCode() + " " + detailOf(r.body()));
        }
        return r.body();
    }

    /** Waits (background refresh only) while the requests of the last hour are at the limit. */
    private void pace() throws InterruptedException {
        boolean logged = false;
        while (s.posthogRequestsPerHour > 0 && requestsLastHour() >= s.posthogRequestsPerHour) {
            if (!logged) {
                log.info("{} PostHog requests in the last hour (limit for the refresh {}): the refresh waits, held answers are served",
                        requestsLastHour(), s.posthogRequestsPerHour);
                logged = true;
            }
            Thread.sleep(1000);
        }
    }

    private void noteSent() {
        synchronized (sent) {
            sent.addLast(System.currentTimeMillis());
        }
    }

    int requestsLastHour() {
        long from = System.currentTimeMillis() - 3_600_000L;
        synchronized (sent) {
            while (!sent.isEmpty() && sent.peekFirst() < from) {
                sent.pollFirst();
            }
            return sent.size();
        }
    }

    private void noteBudget(HttpHeaders h) {
        h.firstValueAsLong(BUDGET_HEADER).ifPresent(budgetLeft::set);
    }

    /**
     * PostHog's own reason for a refusal, cut short; never the request or its key. A refused poll carries it in
     * query_status (error_code, error_message).
     */
    private String detailOf(String body) {
        try {
            JsonNode n = json.readTree(body);
            if (n.path("query_status").isObject()) {
                return cut(reason(n.path("query_status")));
            }
            if (n.has("error_message") || n.has("error_code")) {
                return cut(reason(n));
            }
            return cut(n.path("detail").asText(n.path("code").asText("")));
        } catch (Exception ex) {
            return "";
        }
    }

    private static String reason(JsonNode st) {
        String code = st.path("error_code").asText("");
        String msg = st.path("error_message").asText("");
        if (msg.isEmpty() && code.isEmpty()) {
            return "unknown";
        }
        return code.isEmpty() ? msg : code + ": " + msg;
    }

    private static String cut(String d) {
        return d.length() > 300 ? d.substring(0, 300) : d;
    }
}
