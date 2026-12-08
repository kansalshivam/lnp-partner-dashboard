package org.egov.telemetry.forwarder;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.util.backoff.BackOffExecution;

/** Delivery rules for one event at a time, checked without Kafka or a network. */
class DeliveryTest {

    /** Destination stand-in: answers each request with the given rule and records what it received. */
    static class FakeGateway extends GatewayClient {
        final List<String> requests = new ArrayList<>();
        Function<String, Result> rule = e -> new Result(200, 0);

        FakeGateway(ForwarderSettings s) {
            super(s, null);
        }

        @Override
        public Result send(String event) {
            requests.add(event);
            return rule.apply(event);
        }
    }

    static final String EVENT = "{\"event\":\"application_submitted\",\"uuid\":\"u-1\"}";

    ForwarderSettings s;
    FakeGateway gateway;
    Delivery delivery;

    @BeforeEach
    void setUp() {
        s = new ForwarderSettings();
        s.retryMaxWaitMs = 300_000;
        s.topicIn = "digit-product-telemetry";
        gateway = new FakeGateway(s);
        delivery = new Delivery(gateway, s);
    }

    @Test
    void acceptedEventIsSentOnceOnItsOwn() {
        delivery.deliver(EVENT);
        assertEquals(List.of(EVENT), gateway.requests);
        assertEquals(1, delivery.delivered.get());
    }

    @Test
    void invalidOrTooLargeEventIsNeverRetried() {
        for (int status : new int[] {400, 413}) {
            gateway.rule = e -> new GatewayClient.Result(status, 0);
            assertThrows(Delivery.InvalidEventException.class, () -> delivery.deliver(EVENT), "status " + status);
        }
        assertEquals(0, delivery.retriesSignalled.get());
    }

    @Test
    void serverErrorsCredentialAndLimitsGoToTheRetryTopics() {
        // 401 (credential) and 429 (rate or billing limit) are 4xx but must be retried, never dead-lettered as invalid.
        for (int status : new int[] {-1, 401, 403, 408, 429, 500, 502, 503}) {
            gateway.rule = e -> new GatewayClient.Result(status, 0);
            assertThrows(Delivery.TransientDeliveryException.class, () -> delivery.deliver(EVENT), "status " + status);
        }
        assertEquals(0, delivery.delivered.get());
        assertEquals(8, delivery.retriesSignalled.get());
    }

    @Test
    void rateLimitedWaitsForRetryAfterBeforeHandingOver() {
        gateway.rule = e -> new GatewayClient.Result(429, 300);
        long start = System.nanoTime();
        assertThrows(Delivery.TransientDeliveryException.class, () -> delivery.deliver(EVENT));
        assertTrue((System.nanoTime() - start) / 1_000_000 >= 290, "did not wait for Retry-After");
    }

    @Test
    void retryScheduleIsReadAsGivenAndEnds() {
        s.retrySchedule = "300000, 3600000,7200000,36000000";
        assertArrayEquals(new long[] {300_000, 3_600_000, 7_200_000, 36_000_000}, s.retryScheduleMs());
        BackOffExecution ex = new ScheduleBackOff(s.retryScheduleMs()).start();
        assertEquals(300_000, ex.nextBackOff());
        assertEquals(3_600_000, ex.nextBackOff());
        assertEquals(7_200_000, ex.nextBackOff());
        assertEquals(36_000_000, ex.nextBackOff());
        assertEquals(BackOffExecution.STOP, ex.nextBackOff());
        assertEquals("digit-product-telemetry-dlt", s.topicDlt());
        assertEquals("digit-product-telemetry-4xx-dlt", s.topicDlt4xx());
    }
}
