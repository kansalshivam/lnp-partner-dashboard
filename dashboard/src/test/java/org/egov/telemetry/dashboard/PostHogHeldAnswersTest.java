package org.egov.telemetry.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Answers held in memory and refreshed in the background; PostHog's read budget; PostHog's own reason for a refusal
 * (when the budget runs out, polls come back 400 with the reason in query_status).
 */
class PostHogHeldAnswersTest {

    private HttpServer server;
    private final AtomicInteger posts = new AtomicInteger();
    private final Queue<String> postBodies = new ConcurrentLinkedQueue<>();
    /** What PostHog answers to a start (POST): a finished result whose single value is this number. */
    private final AtomicInteger value = new AtomicInteger(1);
    /** When set, a start is accepted (pending, id q1) and its poll is refused with HTTP 400 and this query_status. */
    private final AtomicReference<String> refusePoll = new AtomicReference<>();
    /** The budget PostHog reports on every answer (-1: no header). */
    private final AtomicLong budget = new AtomicLong(-1);
    /** When above 0, every request is refused with 429 and this Retry-After (seconds), as PostHog's hourly throttle. */
    private final AtomicLong throttleSeconds = new AtomicLong(0);
    private final AtomicInteger requests = new AtomicInteger();

    private DashboardSettings settings;

    private PostHogQueries start(int refreshMinutes, long floorMb) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/projects/7/query/", ex -> {
            String req = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String body;
            int code = 200;
            requests.incrementAndGet();
            if (throttleSeconds.get() > 0) {
                ex.getResponseHeaders().add("Retry-After", Long.toString(throttleSeconds.get()));
                byte[] b = ("{\"type\":\"throttled_error\",\"code\":\"throttled\",\"detail\":\"Request was throttled. Expected available in "
                        + throttleSeconds.get() + " seconds.\"}").getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(429, b.length);
                ex.getResponseBody().write(b);
                ex.close();
                return;
            }
            if ("POST".equals(ex.getRequestMethod())) {
                posts.incrementAndGet();
                postBodies.add(req);
                body = refusePoll.get() != null ? "{\"query_status\":{\"id\":\"q1\",\"complete\":false}}"
                        : "{\"query_status\":null,\"columns\":[\"a\"],\"results\":[[" + value.get() + "]]}";
            } else {
                code = 400;
                body = "{\"query_status\":" + refusePoll.get() + "}";
            }
            if (budget.get() >= 0) {
                ex.getResponseHeaders().add(PostHogQueries.BUDGET_HEADER, Long.toString(budget.get()));
            }
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(code, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.start();
        DashboardSettings s = new DashboardSettings();
        s.posthogHost = "http://127.0.0.1:" + server.getAddress().getPort();
        s.posthogProjectId = "7";
        s.posthogKey = "test-key";
        s.queryWaitSeconds = 30;
        s.refreshMinutes = refreshMinutes;
        s.liveRefreshMinutes = refreshMinutes;
        s.keepWarmHours = 24;
        s.budgetFloorMb = floorMb;
        s.posthogConcurrency = 3;
        s.posthogRequestsPerHour = 1800;
        settings = s;
        return new PostHogQueries(s, false);
    }

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private static final String BUDGET_REFUSAL = "{\"id\":\"q1\",\"complete\":true,\"error\":true,"
            + "\"error_code\":\"query_budget_exceeded\",\"error_message\":\"Query read budget exhausted for this project\"}";

    @Test
    void aPageIsServedFromMemoryWithoutAskingPostHogAgain() throws Exception {
        PostHogQueries q = start(15, 0);
        PostHogQueries.Result first = q.run("k", "SELECT 1");
        assertFalse(first.cached());
        for (int i = 0; i < 20; i++) {
            PostHogQueries.Result again = q.run("k", "SELECT 1");
            assertTrue(again.cached());
            assertEquals(first.asOf(), again.asOf());
        }
        assertEquals(1, posts.get(), "twenty page visits, one PostHog query");
        assertEquals(0, q.refreshDue(), "not due before DASHBOARD_REFRESH_MINUTES");
    }

    @Test
    void theBackgroundRefreshReplacesTheAnswerAndAsksForNewData() throws Exception {
        PostHogQueries q = start(0, 0);
        assertEquals(List.of(List.of(1)), q.run("k", "SELECT 1").rows());
        long firstAsOf = q.run("k", "SELECT 1").asOf();
        value.set(2);
        Thread.sleep(5);
        assertEquals(1, q.refreshDue());
        assertTrue(q.awaitIdle(10_000));
        PostHogQueries.Result r = q.run("k", "SELECT 1");
        assertEquals(List.of(List.of(2)), r.rows());
        assertTrue(r.asOf() > firstAsOf);
        assertFalse(postBodies.peek().contains("force_"), "a page's first question may use PostHog's cached answer");
        assertTrue(postBodies.stream().skip(1).allMatch(b -> b.contains("\"refresh\":\"force_blocking\"")),
                "a background refresh asks for new data");
    }

    @Test
    void aRefusedRefreshKeepsTheLastGoodAnswerAndRecordsPostHogsReason() throws Exception {
        PostHogQueries q = start(0, 0);
        assertEquals(List.of(List.of(1)), q.run("k", "SELECT 1").rows());
        refusePoll.set(BUDGET_REFUSAL);
        assertEquals(1, q.refreshDue());
        assertTrue(q.awaitIdle(10_000));
        PostHogQueries.Result r = q.run("k", "SELECT 1");
        assertEquals(List.of(List.of(1)), r.rows(), "the last good answer stays");
        assertTrue(r.cached());
        String failure = (String) q.status().get("lastFailure");
        assertTrue(failure.contains("query_budget_exceeded") && failure.contains("Query read budget exhausted"), failure);
    }

    @Test
    void aRefusalWithNothingHeldIsAnErrorThatCarriesPostHogsReason() throws Exception {
        PostHogQueries q = start(15, 0);
        refusePoll.set(BUDGET_REFUSAL);
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> q.run("k", "SELECT 1"));
        assertTrue(e.getMessage().contains("HTTP 400") && e.getMessage().contains("query_budget_exceeded")
                && e.getMessage().contains("Query read budget exhausted"), e.getMessage());
    }

    @Test
    void aFinishedQueryWithAnErrorCarriesItsCodeAndMessage() throws Exception {
        PostHogQueries q = start(15, 0);
        // As a pending start, then a poll that completes with an error (not refused): reuse the 400 path's body shape.
        refusePoll.set("{\"id\":\"q1\",\"complete\":true,\"error\":true,\"error_code\":\"timeout\",\"error_message\":\"took too long\"}");
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> q.run("k", "SELECT 1"));
        assertTrue(e.getMessage().contains("timeout") && e.getMessage().contains("took too long"), e.getMessage());
    }

    @Test
    void belowTheBudgetFloorTheBackgroundRefreshWaits() throws Exception {
        PostHogQueries q = start(0, 1); // floor 1 MB
        budget.set(500_000); // PostHog says 0.5 MB left
        q.run("k", "SELECT 1");
        assertEquals(500_000L, q.status().get("budgetRemainingBytes"));
        assertEquals(true, q.status().get("budgetLow"));
        assertEquals(0, q.refreshDue(), "no refresh while the budget is below the floor");
        assertEquals(1, posts.get());
        assertTrue(q.run("k", "SELECT 1").cached(), "pages are still served");
        budget.set(50_000_000_000L);
        q.run("other", "SELECT 2"); // any answer reports the refilled budget
        assertEquals(false, q.status().get("budgetLow"));
        assertEquals(2, q.refreshDue(), "refreshes resume once the budget has refilled");
        assertTrue(q.awaitIdle(10_000));
    }

    @Test
    void aFinishedAnswerTakesOneRequest() throws Exception {
        PostHogQueries q = start(0, 0);
        q.run("k", "SELECT 1");
        assertEquals(1, requests.get(), "blocking mode: no polls when PostHog answers at once");
        assertEquals(1, q.status().get("requestsLastHour"));
    }

    @Test
    void theBackgroundRefreshKeepsToItsHourlyRequestLimit() throws Exception {
        PostHogQueries q = start(0, 0);
        settings.posthogRequestsPerHour = 2;
        q.run("a", "SELECT 1");
        q.run("b", "SELECT 2");
        Thread.sleep(5);
        assertEquals(2, q.refreshDue(), "both are due");
        Thread.sleep(1500);
        assertEquals(2, requests.get(), "at the limit, the refreshes wait instead of sending");
        assertTrue(q.run("a", "SELECT 1").cached(), "pages are still served from memory");
        q.stop();
    }

    @Test
    void aLongThrottleStopsEveryQueryUntilItsTimeAndHeldAnswersAreServed() throws Exception {
        PostHogQueries q = start(0, 0);
        q.run("k", "SELECT 1");
        throttleSeconds.set(600);
        Thread.sleep(5);
        assertEquals(1, q.refreshDue());
        assertTrue(q.awaitIdle(10_000));
        int afterThrottle = requests.get();
        assertTrue((long) q.status().get("throttledUntil") > System.currentTimeMillis() + 500_000, "PostHog's time is kept");
        assertEquals(0, q.refreshDue(), "no refresh while throttled");
        assertTrue(q.run("k", "SELECT 1").cached(), "the held answer is served");
        assertThrows(PostHogQueries.Throttled.class, () -> q.run("new", "SELECT 2"), "a new question is not sent either");
        assertEquals(afterThrottle, requests.get(), "nothing reached PostHog while throttled (asking again extends it)");
    }

    @Test
    void withOneQueryAtATimeAPageStillGetsItsAnswer() throws Exception {
        start(15, 0);
        settings.posthogConcurrency = 1; // a single slot: a page's question must not wait on itself
        PostHogQueries one = new PostHogQueries(settings, false);
        java.util.concurrent.Future<PostHogQueries.Result> r = java.util.concurrent.Executors.newSingleThreadExecutor()
                .submit(() -> one.run("k", "SELECT 1"));
        assertEquals(List.of(List.of(1)), r.get(10, java.util.concurrent.TimeUnit.SECONDS).rows());
    }
}
