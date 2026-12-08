package org.egov.telemetry.cleaner;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.KeyValue;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.Topology;
import org.apache.kafka.streams.kstream.Consumed;
import org.apache.kafka.streams.kstream.KStream;
import org.apache.kafka.streams.kstream.Named;
import org.apache.kafka.streams.kstream.Produced;
import org.apache.kafka.streams.kstream.Repartitioned;

/**
 * read → map/filter → key by account → write.
 *
 * <p>With a list of licence codes (or "*"), the topology is stateless and creates no internal topics.
 *
 * <p>With the list empty (matching mode), payments go through {@link PaymentMatcher}: both licence lifecycle messages and
 * payments are keyed by {@code account|service|application_key} through one repartition topic, and the matcher keeps two stores.
 * Kafka Streams then creates three internal topics, named after the application id:
 * {@code <id>-payment-match-repartition}, {@code <id>-licence-applications-changelog} and
 * {@code <id>-payments-waiting-changelog}.
 */
public final class CleanerTopology {

    private static final ObjectMapper JSON = new ObjectMapper();

    private CleanerTopology() {
    }

    public static Topology build(TelemetrySettings s, EventMapper mapper) {
        StreamsBuilder builder = new StreamsBuilder();
        KStream<String, String> certificates = mapped(builder, s.topicCertificate, EventMapper.Source.CERTIFICATE, mapper);
        KStream<String, String> payments = mapped(builder, s.topicPayment, EventMapper.Source.PAYMENT, mapper);
        toOut(certificates, s);
        if (mapper.matchPayments()) {
            matched(builder, certificates, payments, s, mapper);
        } else {
            toOut(payments, s);
        }
        for (String topic : TelemetrySettings.topics(s.topicAccount)) {
            toOut(mapped(builder, topic, EventMapper.Source.ACCOUNT, mapper), s);
        }
        return builder.build();
    }

    private static KStream<String, String> mapped(StreamsBuilder b, String topic, EventMapper.Source source, EventMapper mapper) {
        return b.stream(topic, Consumed.with(Serdes.String(), Serdes.String()))
                .flatMapValues(value -> mapper.map(source, value));
    }

    private static void toOut(KStream<String, String> events, TelemetrySettings s) {
        events.selectKey((key, event) -> accountOf(event))
                .to(s.topicOut, Produced.with(Serdes.String(), Serdes.String()));
    }

    private static void matched(StreamsBuilder b, KStream<String, String> certificates, KStream<String, String> payments,
                                TelemetrySettings s, EventMapper mapper) {
        b.addStateStore(PaymentMatcher.applicationsStore());
        b.addStateStore(PaymentMatcher.waitingStore());
        KStream<String, String> seen = certificates
                .map((key, event) -> KeyValue.pair(matchKey(event), PaymentMatcher.SEEN), Named.as("licence-application-seen"));
        KStream<String, String> candidates = payments
                .selectKey((key, event) -> matchKey(event), Named.as("payment-key"));
        seen.merge(candidates, Named.as("applications-and-payments"))
                .filter((key, value) -> key != null, Named.as("drop-unkeyed"))
                .repartition(Repartitioned.<String, String>as("payment-match").withKeySerde(Serdes.String()).withValueSerde(Serdes.String()))
                .process(() -> new PaymentMatcher(mapper, Duration.ofMinutes(s.paymentMatchWaitMinutes)),
                        Named.as("payment-matcher"), PaymentMatcher.APPLICATIONS_STORE, PaymentMatcher.WAITING_STORE)
                .to(s.topicOut, Produced.with(Serdes.String(), Serdes.String()));
    }

    /**
     * account|service|application_key of a cleaned event, or null if any is missing. An application number is unique only
     * within a service, so the service is part of the key. A licence bill's code is the service code, or {code}_RENEWAL for a
     * renewal.
     */
    static String matchKey(String event) {
        try {
            JsonNode p = JSON.readTree(event).path("properties");
            String account = p.path("account_id").asText("");
            String app = p.path("application_key").asText("");
            String service = p.hasNonNull("certificate_type_code") ? p.path("certificate_type_code").asText("")
                    : p.path("business_service_code").asText("").replace("_RENEWAL", "");
            return account.isEmpty() || app.isEmpty() || service.isEmpty() ? null : account + "|" + service + "|" + app;
        } catch (Exception e) {
            return null;
        }
    }

    private static String accountOf(String event) {
        try {
            return JSON.readTree(event).path("properties").path("account_id").asText("unknown_account");
        } catch (Exception e) {
            return "unknown_account";
        }
    }
}
