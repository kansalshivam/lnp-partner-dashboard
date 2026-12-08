package org.egov.telemetry.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class Uuid5Test {

    @Test
    void matchesRfcExample() {
        // RFC 9562 Appendix A.4: DNS namespace, name "www.example.com".
        UUID dns = UUID.fromString("6ba7b810-9dad-11d1-80b4-00c04fd430c8");
        assertEquals(UUID.fromString("2ed6657d-e927-568b-95e1-2665a8aea6a2"), Uuid5.of(dns, "www.example.com"));
    }

    @Test
    void sameInputSameId() {
        assertEquals(Uuid5.of(Uuid5.CONTRACT_NAMESPACE, "a|b"), Uuid5.of(Uuid5.CONTRACT_NAMESPACE, "a|b"));
        assertNotEquals(Uuid5.of(Uuid5.CONTRACT_NAMESPACE, "a|b"), Uuid5.of(Uuid5.CONTRACT_NAMESPACE, "a|c"));
    }

    @Test
    void secretChangesApplicationKey() {
        UUID k1 = Uuid5.of(Uuid5.secretNamespace("secret-1"), "APP-0001");
        UUID k2 = Uuid5.of(Uuid5.secretNamespace("secret-2"), "APP-0001");
        assertNotEquals(k1, k2);
    }
}
