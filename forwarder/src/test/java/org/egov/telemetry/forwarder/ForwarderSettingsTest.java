package org.egov.telemetry.forwarder;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ForwarderSettingsTest {

    private static ForwarderSettings good() {
        ForwarderSettings s = new ForwarderSettings();
        s.bootstrapServers = "kafka:9092";
        s.topicIn = "digit-product-telemetry";
        s.groupId = "digit-telemetry-forwarder";
        s.destinationUrl = "https://gateway.example";
        s.projectKey = "phc_x";
        s.partnerId = "egov";
        s.instanceId = "sandbox";
        s.environment = "sandbox";
        s.productVersion = "unknown";
        s.retrySchedule = "";
        s.retryMaxWaitMs = 300_000;
        s.heartbeatMs = 300_000;
        s.authTokenUrl = "";
        return s;
    }

    @Test
    void goodSettingsPassAndEmptyScheduleUsesTheExample() {
        ForwarderSettings s = good();
        assertDoesNotThrow(s::validate);
        assertArrayEquals(new long[] {300_000, 3_600_000, 7_200_000, 36_000_000}, s.retryScheduleMs());
    }

    @Test
    void missingAndWrongValuesStopStartUp() {
        ForwarderSettings s = good();
        s.instanceId = "";
        s.environment = "prod";
        s.destinationUrl = "gateway.example";
        s.retrySchedule = "5m,1h";
        s.authTokenUrl = "https://kc.example/realms/x/protocol/openid-connect/token";
        String m = assertThrows(IllegalStateException.class, s::validate).getMessage();
        assertTrue(m.contains("TELEMETRY_INSTANCE_ID is required"), m);
        assertTrue(m.contains("TELEMETRY_ENVIRONMENT must be one of"), m);
        assertTrue(m.contains("TELEMETRY_DESTINATION_URL must start with"), m);
        assertTrue(m.contains("TELEMETRY_RETRY_SCHEDULE_MS must be numbers"), m);
        assertTrue(m.contains("TELEMETRY_AUTH_CLIENT_ID"), m);
    }

    @Test
    void negativeOrZeroDelaysAreRejected() {
        ForwarderSettings s = good();
        s.retrySchedule = "300000,0";
        assertTrue(assertThrows(IllegalStateException.class, s::validate).getMessage()
                .contains("TELEMETRY_RETRY_SCHEDULE_MS must be positive"));
    }
}
