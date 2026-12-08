package org.egov.telemetry.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

class KafkaSecurityTest {

    private static Map<String, Object> with(Map<String, String> env) {
        return KafkaSecurity.from(env::get);
    }

    @Test
    void noVariablesMeansPlainText() {
        assertTrue(with(Map.of()).isEmpty());
        assertTrue(with(Map.of("KAFKA_SECURITY_PROTOCOL", "plaintext")).isEmpty());
    }

    @Test
    void saslScramBuildsTheLoginLine() {
        Map<String, Object> p = with(Map.of("KAFKA_SECURITY_PROTOCOL", "SASL_SSL", "KAFKA_SASL_MECHANISM",
                "scram-sha-512", "KAFKA_SASL_USERNAME", "telemetry", "KAFKA_SASL_PASSWORD", "p\"w\\d"));
        assertEquals("SASL_SSL", p.get("security.protocol"));
        assertEquals("SCRAM-SHA-512", p.get("sasl.mechanism"));
        assertEquals("org.apache.kafka.common.security.scram.ScramLoginModule required username=\"telemetry\" "
                + "password=\"p\\\"w\\\\d\";", p.get("sasl.jaas.config"));
        assertFalse(p.containsKey("ssl.truststore.location"), "no truststore unless given");
    }

    @Test
    void saslPlainUsesThePlainModule() {
        Map<String, Object> p = with(Map.of("KAFKA_SECURITY_PROTOCOL", "SASL_PLAINTEXT", "KAFKA_SASL_MECHANISM",
                "PLAIN", "KAFKA_SASL_USERNAME", "u", "KAFKA_SASL_PASSWORD", "p"));
        assertTrue(((String) p.get("sasl.jaas.config")).startsWith(
                "org.apache.kafka.common.security.plain.PlainLoginModule required"));
    }

    @Test
    void sslTakesTheTruststore() {
        Map<String, Object> p = with(Map.of("KAFKA_SECURITY_PROTOCOL", "SSL", "KAFKA_SSL_TRUSTSTORE_LOCATION",
                "/etc/kafka/ca.p12", "KAFKA_SSL_TRUSTSTORE_PASSWORD", "secret"));
        assertEquals("/etc/kafka/ca.p12", p.get("ssl.truststore.location"));
        assertEquals("PKCS12", p.get("ssl.truststore.type"));
        assertEquals("secret", p.get("ssl.truststore.password"));
    }

    @Test
    void wrongCombinationsStopWithAClearMessage() {
        assertTrue(assertThrows(IllegalArgumentException.class, () -> with(Map.of("KAFKA_SECURITY_PROTOCOL", "TLS")))
                .getMessage().contains("KAFKA_SECURITY_PROTOCOL"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> with(Map.of("KAFKA_SECURITY_PROTOCOL",
                "SASL_SSL", "KAFKA_SASL_USERNAME", "u", "KAFKA_SASL_PASSWORD", "p"))).getMessage()
                .contains("KAFKA_SASL_MECHANISM"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> with(Map.of("KAFKA_SECURITY_PROTOCOL",
                "SASL_SSL", "KAFKA_SASL_MECHANISM", "PLAIN"))).getMessage().contains("KAFKA_SASL_USERNAME"));
    }

    @Test
    void describeHidesSecrets() {
        String d = KafkaSecurity.describe(with(Map.of("KAFKA_SECURITY_PROTOCOL", "SASL_SSL", "KAFKA_SASL_MECHANISM",
                "PLAIN", "KAFKA_SASL_USERNAME", "u", "KAFKA_SASL_PASSWORD", "topsecret")));
        assertFalse(d.contains("topsecret"));
        assertEquals("PLAINTEXT", KafkaSecurity.describe(with(Map.of())));
    }
}
