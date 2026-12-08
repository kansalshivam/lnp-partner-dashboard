package org.egov.telemetry.common;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;

/**
 * Checks in the background, every 15 s, that the broker answers and accepts this service's login (describe cluster),
 * so a readiness probe can read the last result at once: Kubernetes gives a probe 1 s by default, and a check against
 * an unreachable broker takes seconds. Used by both services' readiness.
 *
 * One admin client is kept for the life of the service (it reconnects by itself). Creating one per check would
 * print the whole client configuration to the log every 15 s.
 */
public final class KafkaReachability {

    /** Result of the last check. {@code checkedAtMillis} is 0 until the first check has finished. */
    public record Result(boolean up, String detail, long checkedAtMillis) {
    }

    private volatile Result last = new Result(false, "first Kafka check pending", 0);
    private final Map<String, Object> config;
    private Admin admin;

    public KafkaReachability(String bootstrapServers, Map<String, ?> security) {
        config = adminConfig(bootstrapServers, security);
        ScheduledExecutorService checker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "kafka-reachability");
            t.setDaemon(true);
            return t;
        });
        checker.scheduleWithFixedDelay(() -> last = checkWith(admin()), 0, 15, TimeUnit.SECONDS);
    }

    public Result last() {
        return last;
    }

    private synchronized Admin admin() {
        if (admin == null) {
            admin = Admin.create(config);
        }
        return admin;
    }

    static Map<String, Object> adminConfig(String bootstrapServers, Map<String, ?> security) {
        Map<String, Object> p = new HashMap<>(security);
        p.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        p.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, 5000);
        p.put(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, 8000);
        return p;
    }

    static Result checkWith(Admin admin) {
        try {
            int brokers = admin.describeCluster().nodes().get(8, TimeUnit.SECONDS).size();
            return new Result(true, brokers + " broker(s)", System.currentTimeMillis());
        } catch (Exception e) {
            Throwable c = e.getCause() != null ? e.getCause() : e;
            return new Result(false, c.getClass().getSimpleName(), System.currentTimeMillis());
        }
    }

    /** One check with a short-lived client (tests and one-off use). */
    static Result check(String bootstrapServers, Map<String, ?> security) {
        try (Admin a = Admin.create(adminConfig(bootstrapServers, security))) {
            return checkWith(a);
        }
    }
}
