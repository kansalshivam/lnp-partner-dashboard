package org.egov.telemetry.forwarder;

import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Delivers one event at a time.
 * <ul>
 *   <li>2xx: done.</li>
 *   <li>400 / 413: the request itself is wrong; {@link InvalidEventException} sends the event straight to the
 *       4xx dead-letter topic, no retry.</li>
 *   <li>Anything else (network, timeout, 5xx, 401/403 credential, 408, 429 rate or billing limit):
 *       {@link TransientDeliveryException}; the event goes through the retry topics, then the dead-letter topic.</li>
 * </ul>
 */
@Component
public class Delivery {

    private static final Logger log = LoggerFactory.getLogger(Delivery.class);

    /** Retry later. */
    public static class TransientDeliveryException extends RuntimeException {
        public TransientDeliveryException(String message) {
            super(message);
        }
    }

    /** Never retry: the destination says the event itself is wrong. */
    public static class InvalidEventException extends RuntimeException {
        public InvalidEventException(String message) {
            super(message);
        }
    }

    private final GatewayClient gateway;
    private final ForwarderSettings s;

    public final AtomicLong delivered = new AtomicLong();
    public final AtomicLong deadLettered = new AtomicLong();
    public final AtomicLong retriesSignalled = new AtomicLong();
    /** Kafka timestamp (ms) of the event being delivered; 0 when nothing is waiting. */
    public final AtomicLong oldestWaitingSinceMs = new AtomicLong();

    public Delivery(GatewayClient gateway, ForwarderSettings s) {
        this.gateway = gateway;
        this.s = s;
    }

    public void deliver(String event) {
        GatewayClient.Result r = gateway.send(event);
        if (r.accepted()) {
            delivered.incrementAndGet();
            return;
        }
        switch (r.status()) {
            case 400 -> throw new InvalidEventException("invalid_event (HTTP 400)");
            case 413 -> throw new InvalidEventException("event_too_large (HTTP 413)");
            default -> {
                retriesSignalled.incrementAndGet();
                if (r.status() == 429 && r.retryAfterMs() > 0) {
                    sleep(Math.min(r.retryAfterMs(), s.retryMaxWaitMs));
                }
                throw new TransientDeliveryException("destination returned " + r.status());
            }
        }
    }

    /** Called for every event that reaches a dead-letter topic. */
    public void countDeadLetter(String topic) {
        deadLettered.incrementAndGet();
        log.warn("Event moved to {}", topic);
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
