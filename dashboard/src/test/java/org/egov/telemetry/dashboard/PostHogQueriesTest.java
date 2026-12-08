package org.egov.telemetry.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Background-mode queries against a fake PostHog: start, poll until complete, cache, errors. */
class PostHogQueriesTest {

    private HttpServer server;

    private final AtomicInteger seen = new AtomicInteger();

    private DashboardSettings settings(int polls, String finalStatus) throws Exception {
        return settings("{\"query_status\":{\"id\":\"q1\",\"complete\":false}}",
                "{\"query_status\":{\"id\":\"q1\",\"complete\":false}}", polls, finalStatus);
    }

    /** A fake PostHog: the start answer, then {@code polls - 1} pending answers, then the final one. Polls must go to q1. */
    private DashboardSettings settings(String startAnswer, String pending, int polls, String finalStatus) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/projects/7/query/", ex -> {
            String body;
            int code = 200;
            if ("POST".equals(ex.getRequestMethod())) {
                String req = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                assertTrue(req.contains("\"refresh\":\"blocking\"") || req.contains("\"refresh\":\"force_blocking\""),
                        "queries are asked in blocking mode (one request), polled only when PostHog has not finished");
                body = startAnswer;
            } else if (!ex.getRequestURI().getPath().endsWith("/query/q1/")) {
                // As PostHog: the query list refuses personal API keys.
                code = 403;
                body = "{\"detail\":\"This action does not support personal API key access\"}";
            } else if (seen.incrementAndGet() < polls) {
                body = pending;
            } else {
                body = finalStatus;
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
        s.refreshMinutes = 15;
        s.keepWarmHours = 24;
        s.budgetFloorMb = 2000;
        s.posthogConcurrency = 3;
        s.posthogRequestsPerHour = 1800;
        return s;
    }

    private DashboardSettings base() {
        DashboardSettings s = new DashboardSettings();
        s.posthogHost = "http://127.0.0.1:" + server.getAddress().getPort();
        s.posthogProjectId = "7";
        s.posthogKey = "test-key";
        s.queryWaitSeconds = 30;
        s.refreshMinutes = 15;
        s.liveRefreshMinutes = 5;
        s.keepWarmHours = 24;
        s.budgetFloorMb = 2000;
        s.posthogConcurrency = 3;
        s.posthogRequestsPerHour = 1800;
        return s;
    }

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void pollsUntilCompleteThenCaches() throws Exception {
        PostHogQueries q = new PostHogQueries(settings(2, "{\"query_status\":{\"id\":\"q1\",\"complete\":true,"
                + "\"results\":{\"columns\":[\"a\"],\"results\":[[1]]}}}"));
        PostHogQueries.Result r = q.run("k", "SELECT 1");
        assertEquals(List.of("a"), r.columns());
        assertEquals(List.of(List.of(1)), r.rows());
        assertFalse(r.cached());
        assertTrue(q.run("k", "SELECT 1").cached());
    }

    @Test
    void aResultPostHogAlreadyHoldsIsUsedWithoutPolling() throws Exception {
        // Seen 31 Oct: a cached answer comes back finished, as the result itself, with "query_status": null.
        PostHogQueries q = new PostHogQueries(settings("{\"is_cached\":true,\"query_status\":null,"
                + "\"columns\":[\"a\"],\"results\":[[2]]}", "", 1, ""));
        PostHogQueries.Result r = q.run("k", "SELECT 2");
        assertEquals(List.of(List.of(2)), r.rows());
        assertEquals(0, seen.get(), "no poll for a finished answer");
    }

    @Test
    void pollsTheStartedQueryEvenWhenPollAnswersOmitItsId() throws Exception {
        PostHogQueries q = new PostHogQueries(settings("{\"query_status\":{\"id\":\"q1\",\"complete\":false}}",
                "{\"query_status\":{\"complete\":false}}", 3,
                "{\"query_status\":{\"complete\":true,\"results\":{\"columns\":[\"a\"],\"results\":[[3]]}}}"));
        assertEquals(List.of(List.of(3)), q.run("k", "SELECT 3").rows());
    }

    @Test
    void aPendingStartWithoutAnIdIsAnErrorNotAPollOfTheQueryList() throws Exception {
        PostHogQueries q = new PostHogQueries(settings("{\"query_status\":{\"complete\":false}}", "", 1, ""));
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> q.run("k", "SELECT 4"));
        assertTrue(e.getMessage().contains("without an id"), e.getMessage());
    }

    @Test
    void whenPostHogThrottlesTheLastAnswerHeldIsServed() throws Exception {
        AtomicInteger starts = new AtomicInteger();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/projects/7/query/", ex -> {
            ex.getRequestBody().readAllBytes();
            boolean first = starts.incrementAndGet() == 1;
            byte[] b = (first ? "{\"query_status\":null,\"columns\":[\"a\"],\"results\":[[5]]}"
                    : "{\"detail\":\"Request was throttled.\"}").getBytes(StandardCharsets.UTF_8);
            if (!first) {
                ex.getResponseHeaders().add("Retry-After", "900");
            }
            ex.sendResponseHeaders(first ? 200 : 429, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.start();
        DashboardSettings s = base();
        s.refreshMinutes = 0; // due at once, so the background refresh asks PostHog again
        PostHogQueries q = new PostHogQueries(s, false);
        assertEquals(List.of(List.of(5)), q.run("k", "SELECT 5").rows());
        assertEquals(1, q.refreshDue());
        assertTrue(q.awaitIdle(10_000));
        assertEquals(2, starts.get(), "the refresh asked PostHog and was throttled");
        PostHogQueries.Result again = q.run("k", "SELECT 5");
        assertEquals(List.of(List.of(5)), again.rows());
        assertTrue(again.cached());
        PostHogQueries.Throttled t = assertThrows(PostHogQueries.Throttled.class, () -> q.run("other", "SELECT 6"));
        assertEquals(900, t.retryAfterSeconds);
    }

    @Test
    void aShortThrottleIsWaitedOut() throws Exception {
        AtomicInteger starts = new AtomicInteger();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/projects/7/query/", ex -> {
            ex.getRequestBody().readAllBytes();
            boolean first = starts.incrementAndGet() == 1;
            byte[] b = (first ? "{\"detail\":\"Request was throttled. Expected available in 1 second.\"}"
                    : "{\"query_status\":null,\"columns\":[\"a\"],\"results\":[[8]]}").getBytes(StandardCharsets.UTF_8);
            if (first) {
                ex.getResponseHeaders().add("Retry-After", "1");
            }
            ex.sendResponseHeaders(first ? 429 : 200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.start();
        DashboardSettings s = new DashboardSettings();
        s.posthogHost = "http://127.0.0.1:" + server.getAddress().getPort();
        s.posthogProjectId = "7";
        s.posthogKey = "test-key";
        s.queryWaitSeconds = 30;
        assertEquals(List.of(List.of(8)), new PostHogQueries(s).run("k", "SELECT 8").rows());
        assertEquals(2, starts.get());
    }

    @Test
    void identicalRequestsArrivingTogetherShareOneQuery() throws Exception {
        AtomicInteger starts = new AtomicInteger();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/projects/7/query/", ex -> {
            ex.getRequestBody().readAllBytes();
            if ("POST".equals(ex.getRequestMethod())) {
                starts.incrementAndGet();
            }
            byte[] b = ("POST".equals(ex.getRequestMethod()) ? "{\"query_status\":{\"id\":\"q1\",\"complete\":false}}"
                    : "{\"query_status\":{\"complete\":true,\"results\":{\"columns\":[\"a\"],\"results\":[[7]]}}}")
                    .getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(4));
        server.start();
        DashboardSettings s = new DashboardSettings();
        s.posthogHost = "http://127.0.0.1:" + server.getAddress().getPort();
        s.posthogProjectId = "7";
        s.posthogKey = "test-key";
        s.queryWaitSeconds = 30;
        s.posthogConcurrency = 3;
        s.posthogRequestsPerHour = 1800;
        PostHogQueries q = new PostHogQueries(s);
        List<java.util.concurrent.CompletableFuture<PostHogQueries.Result>> all = java.util.stream.IntStream.range(0, 5)
                .mapToObj(i -> java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    try {
                        return q.run("same", "SELECT 7");
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    }
                })).toList();
        for (var f : all) {
            assertEquals(List.of(List.of(7)), f.get().rows());
        }
        assertEquals(1, starts.get(), "one PostHog query for five identical requests");
    }

    @Test
    void aFailedQueryIsAnErrorNotAnEmptyAnswer() throws Exception {
        PostHogQueries q = new PostHogQueries(settings(1, "{\"query_status\":{\"id\":\"q1\",\"complete\":true,"
                + "\"error\":true,\"error_message\":\"syntax\"}}"));
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> q.run("k", "SELEC 1"));
        assertTrue(e.getMessage().contains("syntax"));
    }

    @Test
    void stopsWaitingAfterTheLimit() throws Exception {
        DashboardSettings s = settings(Integer.MAX_VALUE, "");
        s.queryWaitSeconds = 2;
        PostHogQueries q = new PostHogQueries(s);
        assertThrows(IllegalStateException.class, () -> q.run("k", "SELECT 1"));
    }
}
