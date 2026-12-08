package org.egov.telemetry.forwarder;

import org.egov.telemetry.common.KafkaReachability;
import org.egov.telemetry.common.KafkaSecurity;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.ListOffsetsResult;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.egov.telemetry.common.Uuid5;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.annotation.EnableKafkaRetryTopic;
import org.springframework.kafka.retrytopic.RetryTopicConfiguration;
import org.springframework.kafka.retrytopic.RetryTopicConfigurationBuilder;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootApplication
@EnableKafka
@EnableKafkaRetryTopic
@EnableScheduling
public class ForwarderApplication {

    public static void main(String[] args) {
        SpringApplication.run(ForwarderApplication.class, args);
    }

    @Bean
    ConsumerFactory<String, String> consumerFactory(ForwarderSettings s) {
        Map<String, Object> p = new HashMap<>();
        p.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, s.bootstrapServers);
        p.putAll(KafkaSecurity.fromEnvironment());
        p.put(ConsumerConfig.GROUP_ID_CONFIG, s.groupId);
        p.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        p.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        p.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 100);
        p.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        p.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        return new DefaultKafkaConsumerFactory<>(p);
    }

    @Bean
    KafkaTemplate<String, String> dlqTemplate(ForwarderSettings s) {
        Map<String, Object> p = new HashMap<>();
        p.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, s.bootstrapServers);
        p.putAll(KafkaSecurity.fromEnvironment());
        p.put(ProducerConfig.ACKS_CONFIG, "all");
        p.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        p.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(p));
    }

    /**
     * One event per call. The offset is committed after the listener returns: the event was accepted, or it was
     * handed to a retry or dead-letter topic (written with acks=all before the commit).
     */
    @Bean
    ConcurrentKafkaListenerContainerFactory<String, String> recordFactory(ConsumerFactory<String, String> cf,
                                                                         ForwarderSettings s) {
        ConcurrentKafkaListenerContainerFactory<String, String> f = new ConcurrentKafkaListenerContainerFactory<>();
        f.setConsumerFactory(cf);
        f.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        f.setAutoStartup(s.enabled);
        return f;
    }

    /**
     * Retry topics and two dead-letter topics:
     * 400/413 go straight to {topic}-4xx-dlt; every other failure goes through one retry topic per delay in
     * TELEMETRY_RETRY_SCHEDULE_MS ({topic}-retry-0, -1, ...), then to {topic}-dlt.
     * Topics are created beforehand (no CREATE permission needed).
     */
    @Bean
    RetryTopicConfiguration retryTopics(KafkaTemplate<String, String> dlqTemplate, ForwarderSettings s) {
        ScheduleBackOff schedule = new ScheduleBackOff(s.retryScheduleMs());
        return RetryTopicConfigurationBuilder.newInstance()
                .includeTopic(s.topicIn)
                .customBackoff(schedule)
                .maxAttempts(schedule.steps() + 1)
                .suffixTopicsWithIndexValues()
                .notRetryOn(Delivery.InvalidEventException.class)
                .dltRoutingRules(Map.of("-4xx", Set.of(Delivery.InvalidEventException.class)))
                .doNotAutoCreateRetryTopics()
                .listenerFactory("recordFactory")
                .dltHandlerMethod("deadLetters", "onDeadLetter")
                .create(dlqTemplate);
    }

    /**
     * Readiness includes this: a light check that the broker accepts this service's Kafka login (describe cluster).
     * The check runs in the background every 15 s and the probe reads the last result, so the probe answers at once
     * (Kubernetes gives a probe 1 s by default) even while Kafka is unreachable and a check takes seconds.
     * Not part of liveness, so a wrong password shows as "not ready" instead of a restart loop.
     */
    @Bean("kafka")
    HealthIndicator kafkaHealth(ForwarderSettings s) {
        KafkaReachability broker = new KafkaReachability(s.bootstrapServers, KafkaSecurity.fromEnvironment());
        return () -> {
            if (!s.enabled) {
                return Health.up().withDetail("state", "paused (TELEMETRY_ENABLED=false)").build();
            }
            KafkaReachability.Result b = broker.last();
            return (b.up() ? Health.up() : Health.down()).withDetail("broker", b.detail()).build();
        };
    }

    /** Counts events reaching either dead-letter topic (reported in the heartbeat). */
    @Component("deadLetters")
    static class DeadLetters {
        private final Delivery delivery;

        DeadLetters(Delivery delivery) {
            this.delivery = delivery;
        }

        public void onDeadLetter(ConsumerRecord<String, String> record) {
            delivery.countDeadLetter(record.topic());
        }
    }

    @Component
    static class Listener {
        private final Delivery delivery;

        Listener(Delivery delivery) {
            this.delivery = delivery;
        }

        @KafkaListener(topics = "${TELEMETRY_TOPIC_OUT:digit-product-telemetry}",
                groupId = "${TELEMETRY_GROUP_ID:digit-telemetry-forwarder}", containerFactory = "recordFactory")
        void onEvent(ConsumerRecord<String, String> record) {
            if (record.timestamp() > 0) {
                delivery.oldestWaitingSinceMs.set(record.timestamp());
            }
            try {
                delivery.deliver(record.value());
            } finally {
                delivery.oldestWaitingSinceMs.set(0);
            }
        }
    }

    /** Heartbeat every TELEMETRY_HEARTBEAT_MS (default 5 minutes); carries no account data. */
    @Component
    static class Heartbeat {
        private static Map<String, Object> adminConfig(ForwarderSettings s) {
            Map<String, Object> p = new HashMap<>(KafkaSecurity.fromEnvironment());
            p.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, s.bootstrapServers);
            return p;
        }

        private static final Logger log = LoggerFactory.getLogger(Heartbeat.class);
        private final ObjectMapper json = new ObjectMapper();
        private final ForwarderSettings s;
        private final Delivery delivery;
        private final GatewayClient gateway;
        private final AtomicLong lastDelivered = new AtomicLong();
        private final AtomicLong lastDeadLettered = new AtomicLong();

        Heartbeat(ForwarderSettings s, Delivery delivery, GatewayClient gateway) {
            this.s = s;
            this.delivery = delivery;
            this.gateway = gateway;
        }

        @Scheduled(fixedDelayString = "${TELEMETRY_HEARTBEAT_MS:300000}", initialDelayString = "${TELEMETRY_HEARTBEAT_MS:300000}")
        void beat() {
            if (!s.enabled) {
                return;
            }
            long d = delivery.delivered.get();
            long dl = delivery.deadLettered.get();
            Instant slot = Instant.now().truncatedTo(ChronoUnit.SECONDS);
            ObjectNode p = json.createObjectNode();
            p.put("events_sent", d - lastDelivered.get());
            long waiting = lag();
            if (waiting < 0) {
                // The contract allows no "unknown" value; report 0 and say so in the log.
                log.warn("Could not read the forwarder's lag; heartbeat reports events_waiting=0");
                waiting = 0;
            }
            long since = delivery.oldestWaitingSinceMs.get();
            p.put("events_waiting", waiting);
            p.put("oldest_waiting_seconds", since > 0 ? Math.max(0, (System.currentTimeMillis() - since) / 1000) : 0);
            p.put("events_dead_lettered", dl - lastDeadLettered.get());
            p.put("interval_minutes", 5); // fixed by the contract; TELEMETRY_HEARTBEAT_MS is shortened only in tests
            p.put("schema_version", 1);
            p.put("partner_id", s.partnerId);
            p.put("instance_id", s.instanceId);
            p.put("environment", s.environment);
            p.put("product_version", s.productVersion);
            p.put("producer", "telemetry_forwarder");
            p.put("count", 1);
            p.put("$process_person_profile", false);
            p.put("$geoip_disable", true);
            ObjectNode e = json.createObjectNode();
            e.put("event", "telemetry_heartbeat");
            e.put("distinct_id", "instance:" + s.instanceId);
            e.put("uuid", Uuid5.of(Uuid5.CONTRACT_NAMESPACE, "telemetry_heartbeat|" + s.instanceId + "|" + slot).toString());
            e.put("timestamp", slot.toString());
            e.set("properties", p);
            if (gateway.send(e.toString()).accepted()) {
                lastDelivered.set(d);
                lastDeadLettered.set(dl);
            } else {
                log.info("Heartbeat not delivered; destination unavailable");
            }
        }

        private long lag() {
            try (Admin admin = Admin.create(adminConfig(s))) {
                Map<TopicPartition, OffsetAndMetadata> committed =
                        admin.listConsumerGroupOffsets(s.groupId).partitionsToOffsetAndMetadata().get();
                Map<TopicPartition, OffsetSpec> latest = new HashMap<>();
                committed.keySet().forEach(tp -> latest.put(tp, OffsetSpec.latest()));
                Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> ends = admin.listOffsets(latest).all().get();
                long lag = 0;
                for (var entry : committed.entrySet()) {
                    lag += Math.max(0, ends.get(entry.getKey()).offset() - entry.getValue().offset());
                }
                return lag;
            } catch (Exception e) {
                return -1;
            }
        }
    }

    @RestController
    static class StatsController {
        private final Delivery delivery;

        StatsController(Delivery delivery) {
            this.delivery = delivery;
        }

        @GetMapping("/stats")
        Map<String, Long> stats() {
            Map<String, Long> m = new LinkedHashMap<>();
            m.put("events_delivered", delivery.delivered.get());
            m.put("events_dead_lettered", delivery.deadLettered.get());
            m.put("retries_signalled", delivery.retriesSignalled.get());
            return m;
        }
    }
}
