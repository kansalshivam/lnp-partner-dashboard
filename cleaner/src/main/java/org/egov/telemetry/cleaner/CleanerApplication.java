package org.egov.telemetry.cleaner;

import org.egov.telemetry.common.KafkaReachability;
import org.egov.telemetry.common.KafkaSecurity;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.StreamsConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootApplication
public class CleanerApplication {

    private static final Logger log = LoggerFactory.getLogger(CleanerApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(CleanerApplication.class, args);
    }

    @Bean
    EventMapper eventMapper(TelemetrySettings settings) {
        return new EventMapper(settings);
    }

    /** The running Kafka Streams client, shared with the readiness check. */
    @Bean
    AtomicReference<KafkaStreams> streamsRef() {
        return new AtomicReference<>();
    }

    /**
     * Readiness includes this: UP while Kafka Streams runs (or telemetry is paused) and the broker answers, DOWN when
     * Streams stopped on an error such as a refused Kafka login or missing permission, or the broker cannot be
     * reached (Streams itself stays RUNNING while the broker is unreachable). The broker check runs in the
     * background, so the probe answers at once. Not part of liveness, so a wrong setting or a Kafka outage shows
     * as "not ready" instead of a restart loop.
     */
    @Bean("kafkaStreams")
    HealthIndicator kafkaStreamsHealth(TelemetrySettings s, AtomicReference<KafkaStreams> ref) {
        KafkaReachability broker = new KafkaReachability(s.bootstrapServers, KafkaSecurity.fromEnvironment());
        return () -> {
            if (!s.enabled) {
                return Health.up().withDetail("state", "paused (TELEMETRY_ENABLED=false)").build();
            }
            KafkaStreams k = ref.get();
            if (k == null) {
                return Health.down().withDetail("state", "not started").build();
            }
            KafkaStreams.State st = k.state();
            boolean ok = st == KafkaStreams.State.RUNNING || st == KafkaStreams.State.REBALANCING;
            KafkaReachability.Result b = broker.last();
            return (ok && b.up() ? Health.up() : Health.down()).withDetail("state", st.name())
                    .withDetail("broker", b.detail()).build();
        };
    }

    /**
     * Liveness includes this: DOWN only when Kafka Streams has stopped for good (ERROR, PENDING_ERROR, or
     * NOT_RUNNING after it was started), which it does not recover from by itself, for example after its topics
     * were removed. Kubernetes then restarts the pod. A Kafka outage alone keeps Streams RUNNING or REBALANCING,
     * so it never causes a restart (that stays a readiness matter).
     */
    @Bean("kafkaStreamsAlive")
    HealthIndicator kafkaStreamsAlive(TelemetrySettings s, AtomicReference<KafkaStreams> ref) {
        return () -> {
            KafkaStreams k = ref.get();
            if (!s.enabled || k == null) {
                return Health.up().build();
            }
            KafkaStreams.State st = k.state();
            boolean dead = st == KafkaStreams.State.ERROR || st == KafkaStreams.State.PENDING_ERROR
                    || st == KafkaStreams.State.NOT_RUNNING || st == KafkaStreams.State.PENDING_SHUTDOWN;
            return (dead ? Health.down() : Health.up()).withDetail("state", st.name()).build();
        };
    }

    /** Runs the Kafka Streams topology for the life of the application. */
    @Bean
    SmartLifecycle cleanerStreams(TelemetrySettings s, EventMapper mapper, AtomicReference<KafkaStreams> ref) {
        return new SmartLifecycle() {
            private KafkaStreams streams;

            @Override
            public void start() {
                if (!s.enabled) {
                    log.info("TELEMETRY_ENABLED=false: cleaner paused");
                    return;
                }
                Properties p = new Properties();
                p.put(StreamsConfig.APPLICATION_ID_CONFIG, s.streamsApplicationId());
                p.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, s.bootstrapServers);
                p.put(StreamsConfig.PROCESSING_GUARANTEE_CONFIG, StreamsConfig.AT_LEAST_ONCE);
                p.put(StreamsConfig.STATE_DIR_CONFIG, s.stateDir);
                p.put(StreamsConfig.consumerPrefix("auto.offset.reset"), "earliest");
                Map<String, Object> security = KafkaSecurity.fromEnvironment();
                p.putAll(security);
                streams = new KafkaStreams(CleanerTopology.build(s, mapper), p);
                ref.set(streams);
                streams.start();
                log.info("Cleaner started: application.id={}, out={}, kafka security={}", s.streamsApplicationId(), s.topicOut,
                        KafkaSecurity.describe(security));
            }

            @Override
            public void stop() {
                if (streams != null) {
                    streams.close();
                }
            }

            @Override
            public boolean isRunning() {
                return streams != null && streams.state().isRunningOrRebalancing();
            }
        };
    }

    /** Counters only; never message content. */
    @RestController
    static class StatsController {
        private final EventMapper mapper;
        private final AtomicReference<KafkaStreams> streams;

        StatsController(EventMapper mapper, AtomicReference<KafkaStreams> streams) {
            this.mapper = mapper;
            this.streams = streams;
        }

        /** Payments waiting now, read from this instance's own store partitions; -1 while they are being moved or restored. */
        private long waiting() {
            try {
                KafkaStreams k = streams.get();
                if (k == null) {
                    return -1;
                }
                return k.store(org.apache.kafka.streams.StoreQueryParameters.fromNameAndType(PaymentMatcher.WAITING_STORE,
                        org.apache.kafka.streams.state.QueryableStoreTypes.<String, String>keyValueStore())).approximateNumEntries();
            } catch (RuntimeException e) {
                return -1;
            }
        }

        @GetMapping("/stats")
        Map<String, Long> stats() {
            Map<String, Long> m = new LinkedHashMap<>();
            m.put("events_written", mapper.written.get());
            m.put("messages_dropped", mapper.dropped.get());
            m.put("messages_unreadable", mapper.unreadable.get());
            m.put("events_rejected_by_allow_list", mapper.rejectedByAllowList.get());
            if (mapper.matchPayments()) {
                m.put("payments_matched", mapper.paymentsMatched.get());
                m.put("payments_waiting", waiting());
                m.put("payments_not_licence", mapper.paymentsNotLicence.get());
            }
            return m;
        }
    }
}
