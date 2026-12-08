package org.egov.telemetry.dashboard;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * At start, checks that the stored copies exist in the PostHog project, then asks the
 * default pages' questions in the background (every figure and list, eGov's view and each instance's, last 30 days),
 * so the first visitor is served from memory. It uses one PostHog slot fewer than the service has, leaving one for pages.
 */
@Component
public class Warmup {

    private static final Logger log = LoggerFactory.getLogger(Warmup.class);
    static final String COPIES_CHECK = "SELECT (SELECT count() FROM lnp_backend_events) AS backend_rows, "
            + "(SELECT count() FROM lnp_screen_events) AS screen_rows, (SELECT count() FROM lnp_event_ids) AS event_ids";

    private final DashboardSettings s;
    private final Figures figures;
    private final PostHogQueries posthog;

    public Warmup(DashboardSettings s, Figures figures, PostHogQueries posthog) {
        this.s = s;
        this.figures = figures;
        this.posthog = posthog;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        Thread t = new Thread(this::warm, "dashboard-warmup");
        t.setDaemon(true);
        t.start();
    }

    /** The questions asked at start, as {key, sql, refresh minutes}. */
    List<String[]> questions() {
        String env = ApiController.environmentFor(null, s);
        List<List<String>> scopes = new ArrayList<>();
        scopes.add(List.of());
        s.instances().forEach(i -> scopes.add(List.of(i.id())));
        List<String[]> out = new ArrayList<>();
        for (List<String> sc : scopes) {
            for (Figures.Figure f : figures.list()) {
                out.add(new String[] {ApiController.figureKey(f.id(), Figures.Period.D30, sc, env),
                        Figures.sql(f, sc, s, Figures.Period.D30, env), Integer.toString(f.live() ? s.liveRefreshMinutes : s.refreshMinutes)});
            }
            for (Figures.Figure d : figures.details()) {
                out.add(new String[] {ApiController.detailKey(d.id(), sc, env), Figures.detailSql(d, sc, s, null, env),
                        Integer.toString(s.refreshMinutes)});
            }
        }
        return out;
    }

    void warm() {
        try {
            PostHogQueries.Result r = posthog.run("check:stored-copies", COPIES_CHECK);
            log.info("stored copies in PostHog: {} = {}", r.columns(), r.rows());
        } catch (Exception e) {
            log.error("the stored copies (lnp_backend_events, lnp_screen_events, lnp_event_ids) cannot be read in PostHog "
                    + "project {}: {}. Every figure needs them: create them as in posthog/README.md.", s.posthogProjectId, e.getMessage());
            return;
        }
        if (!s.warmAtStart) {
            return;
        }
        List<String[]> qs = questions();
        long t0 = System.currentTimeMillis();
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, s.posthogConcurrency - 1));
        int[] failed = {0};
        for (String[] q : qs) {
            pool.submit(() -> {
                try {
                    posthog.run(q[0], q[1], Integer.parseInt(q[2]));
                } catch (Exception e) {
                    synchronized (failed) {
                        failed[0]++;
                    }
                }
            });
        }
        pool.shutdown();
        try {
            pool.awaitTermination(1, TimeUnit.HOURS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        log.info("warm-up: {} questions asked in {} s, {} without an answer; PostHog budget left {} bytes", qs.size(),
                (System.currentTimeMillis() - t0) / 1000, failed[0], posthog.status().get("budgetRemainingBytes"));
    }
}
