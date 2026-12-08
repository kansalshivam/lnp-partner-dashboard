package org.egov.telemetry.cleaner;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.KeyValue;
import org.apache.kafka.streams.processor.PunctuationType;
import org.apache.kafka.streams.processor.api.Processor;
import org.apache.kafka.streams.processor.api.ProcessorContext;
import org.apache.kafka.streams.processor.api.Record;
import org.apache.kafka.streams.state.KeyValueIterator;
import org.apache.kafka.streams.state.KeyValueStore;
import org.apache.kafka.streams.state.StoreBuilder;
import org.apache.kafka.streams.state.Stores;

/**
 * Matching mode: sends a payment only if its application is a licence application.
 *
 * <p>Input is keyed by {@code account|service|application_key}. A value of {@link #SEEN} says the licence service sent a message
 * for that application (it is a licence application); any other value is a cleaned payment event. This is the test the
 * licence service itself applies to billing-create-payment: it looks the bill's consumer code up as an application number,
 * and a bill for another product simply does not match.
 *
 * <p>A payment for an application not seen yet waits (for example an application older than the topic's retention, or
 * when payments are read ahead of applications at start-up). When the licence service moves that application, which it
 * does within seconds of a settled payment, the payment is released. Payments still unmatched after the wait are another
 * product's and are dropped, counted in {@code payments_not_licence}. Both stores are backed by changelog topics, so a
 * restart loses neither. Output is keyed by account, like every other cleaned event.
 */
final class PaymentMatcher implements Processor<String, String, String, String> {

    static final String SEEN = "A";
    static final String APPLICATIONS_STORE = "licence-applications";
    static final String WAITING_STORE = "payments-waiting";

    private final EventMapper mapper;
    private final long waitMillis;
    private ProcessorContext<String, String> context;
    private KeyValueStore<String, Long> applications;
    private KeyValueStore<String, String> waiting;

    PaymentMatcher(EventMapper mapper, Duration wait) {
        this.mapper = mapper;
        this.waitMillis = wait.toMillis();
    }

    static StoreBuilder<KeyValueStore<String, Long>> applicationsStore() {
        return Stores.keyValueStoreBuilder(Stores.inMemoryKeyValueStore(APPLICATIONS_STORE), Serdes.String(), Serdes.Long());
    }

    static StoreBuilder<KeyValueStore<String, String>> waitingStore() {
        return Stores.keyValueStoreBuilder(Stores.inMemoryKeyValueStore(WAITING_STORE), Serdes.String(), Serdes.String());
    }

    @Override
    public void init(ProcessorContext<String, String> context) {
        this.context = context;
        this.applications = context.getStateStore(APPLICATIONS_STORE);
        this.waiting = context.getStateStore(WAITING_STORE);
        context.schedule(Duration.ofSeconds(30), PunctuationType.WALL_CLOCK_TIME, this::expire);
    }

    @Override
    public void process(Record<String, String> record) {
        String key = record.key();
        String value = record.value();
        if (key == null || value == null) {
            return;
        }
        if (SEEN.equals(value)) {
            if (applications.get(key) == null) {
                applications.put(key, record.timestamp());
            }
            release(key);
            return;
        }
        if (applications.get(key) != null) {
            send(key, value, record.timestamp());
            return;
        }
        // Wait key: account|service|application_key|<event uuid>, so a re-read message replaces itself instead of piling up.
        String waitKey = key + "|" + uuidOf(value);
        waiting.put(waitKey, context.currentSystemTimeMs() + "|" + record.timestamp() + "|" + value);
    }

    private void release(String key) {
        List<KeyValue<String, String>> found = new ArrayList<>();
        try (KeyValueIterator<String, String> it = waiting.prefixScan(key + "|", new StringSerializer())) {
            it.forEachRemaining(found::add);
        }
        for (KeyValue<String, String> kv : found) {
            waiting.delete(kv.key);
            String[] parts = kv.value.split("\\|", 3);
            send(key, parts[2], Long.parseLong(parts[1]));
        }
    }

    private void expire(long now) {
        List<String> old = new ArrayList<>();
        try (KeyValueIterator<String, String> it = waiting.all()) {
            while (it.hasNext()) {
                KeyValue<String, String> kv = it.next();
                long since = Long.parseLong(kv.value.substring(0, kv.value.indexOf('|')));
                if (now - since >= waitMillis) {
                    old.add(kv.key);
                }
            }
        }
        for (String k : old) {
            waiting.delete(k);
            mapper.paymentsNotLicence.incrementAndGet();
        }
    }

    private void send(String key, String event, long timestamp) {
        String account = key.substring(0, key.indexOf('|'));
        context.forward(new Record<>(account, event, timestamp));
        mapper.paymentsMatched.incrementAndGet();
        mapper.written.incrementAndGet();
    }

    private static String uuidOf(String event) {
        int i = event.indexOf("\"uuid\":\"");
        if (i < 0) {
            return Integer.toHexString(event.hashCode());
        }
        int start = i + 8;
        return event.substring(start, event.indexOf('"', start));
    }
}
