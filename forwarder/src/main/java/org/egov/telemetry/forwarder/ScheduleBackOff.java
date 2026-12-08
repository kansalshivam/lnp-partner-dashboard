package org.egov.telemetry.forwarder;

import java.util.Arrays;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.BackOffExecution;

/**
 * Retry delays given as an explicit list (TELEMETRY_RETRY_SCHEDULE_MS, e.g. 5 min, 1 h, 2 h, 10 h).
 * Each delay becomes one retry topic; after the last one the event goes to the dead-letter topic.
 */
public class ScheduleBackOff implements BackOff {

    private final long[] delaysMs;

    public ScheduleBackOff(long[] delaysMs) {
        if (delaysMs.length == 0) {
            throw new IllegalArgumentException("TELEMETRY_RETRY_SCHEDULE_MS needs at least one delay");
        }
        this.delaysMs = delaysMs.clone();
    }

    public int steps() {
        return delaysMs.length;
    }

    @Override
    public BackOffExecution start() {
        return new BackOffExecution() {
            private int next;

            @Override
            public long nextBackOff() {
                return next < delaysMs.length ? delaysMs[next++] : STOP;
            }
        };
    }

    @Override
    public String toString() {
        return "ScheduleBackOff" + Arrays.toString(delaysMs);
    }
}
