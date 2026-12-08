package org.egov.telemetry.common;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SettingsCheckTest {

    @Test
    void validSettingsPass() {
        assertDoesNotThrow(() -> new SettingsCheck("x").required("A", "sandbox").id("A", "sandbox")
                .environment("E", "sandbox").maxLength("V", "1.2", 64).done());
    }

    @Test
    void everyProblemIsReportedAtOnce() {
        SettingsCheck c = new SettingsCheck("forwarder").required("TELEMETRY_PARTNER_ID", "")
                .id("TELEMETRY_INSTANCE_ID", "Test_LTS").environment("TELEMETRY_ENVIRONMENT", "prod");
        assertEquals(3, c.problems().size());
        IllegalStateException e = assertThrows(IllegalStateException.class, c::done);
        assertTrue(e.getMessage().contains("TELEMETRY_PARTNER_ID is required"));
        assertTrue(e.getMessage().contains("TELEMETRY_INSTANCE_ID must be lower-case"));
        assertTrue(e.getMessage().contains("TELEMETRY_ENVIRONMENT must be one of"));
    }

    @Test
    void idRuleMatchesTheContract() {
        assertTrue(new SettingsCheck("x").id("I", "a").problems().size() == 1, "too short");
        assertTrue(new SettingsCheck("x").id("I", "-ab").problems().size() == 1, "leading dash");
        assertTrue(new SettingsCheck("x").id("I", "ab-1").problems().isEmpty());
    }
}
