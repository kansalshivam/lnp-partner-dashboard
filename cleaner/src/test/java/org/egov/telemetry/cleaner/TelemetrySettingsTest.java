package org.egov.telemetry.cleaner;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TelemetrySettingsTest {

    private static TelemetrySettings good() {
        TelemetrySettings s = new TelemetrySettings();
        s.bootstrapServers = "kafka:9092";
        s.topicCertificate = "certificate-lifecycle-events";
        s.topicPayment = "billing-create-payment";
        s.topicAccount = "";
        s.topicOut = "digit-product-telemetry";
        s.partnerId = "egov";
        s.instanceId = "sandbox";
        s.environment = "uat";
        s.productVersion = "unknown";
        s.instanceSecret = "a-long-random-secret";
        s.applicationId = "digit-telemetry-cleaner";
        s.paymentMatchWaitMinutes = 10;
        return s;
    }

    @Test
    void goodSettingsPass() {
        assertDoesNotThrow(good()::validate);
    }

    @Test
    void missingSecretAndBadIdsStopStartUp() {
        TelemetrySettings s = good();
        s.instanceSecret = " ";
        s.partnerId = "eGov";
        String m = assertThrows(IllegalStateException.class, s::validate).getMessage();
        assertTrue(m.contains("TELEMETRY_INSTANCE_SECRET is required"), m);
        assertTrue(m.contains("TELEMETRY_PARTNER_ID must be lower-case"), m);
    }

    @Test
    void matchingModeHasItsOwnStreamsGroupSoARollingUpdateCannotCollide() {
        TelemetrySettings s = good();
        s.licenceBusinessServices = "";
        org.junit.jupiter.api.Assertions.assertEquals("digit-telemetry-cleaner-matching", s.streamsApplicationId());
        s.licenceBusinessServices = "TRADE_LICENSE";
        org.junit.jupiter.api.Assertions.assertEquals("digit-telemetry-cleaner", s.streamsApplicationId());
    }

    @Test
    void paymentWaitOutsideOneMinuteToADayStopsStartUp() {
        TelemetrySettings s = good();
        s.paymentMatchWaitMinutes = 0;
        String m = assertThrows(IllegalStateException.class, s::validate).getMessage();
        assertTrue(m.contains("TELEMETRY_PAYMENT_MATCH_WAIT_MINUTES"), m);
    }
}
