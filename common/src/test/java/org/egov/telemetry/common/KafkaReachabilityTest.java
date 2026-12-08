package org.egov.telemetry.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

class KafkaReachabilityTest {

    @Test
    void unreachableBrokerIsDownWithAReason() {
        long t0 = System.currentTimeMillis();
        KafkaReachability.Result r = KafkaReachability.check("127.0.0.1:1", Map.of());
        assertFalse(r.up());
        assertFalse(r.detail().isBlank());
        assertTrue(r.checkedAtMillis() >= t0);
        assertTrue(System.currentTimeMillis() - t0 < 15_000, "a check must give up within its timeouts");
    }

    @Test
    void probeAnswersAtOnceBeforeTheFirstCheckEnds() {
        long t0 = System.currentTimeMillis();
        KafkaReachability k = new KafkaReachability("127.0.0.1:1", Map.of());
        KafkaReachability.Result r = k.last();
        assertTrue(System.currentTimeMillis() - t0 < 1_000, "reading the result must not wait for Kafka");
        assertFalse(r.up());
        assertEquals("first Kafka check pending", r.detail());
    }
}
