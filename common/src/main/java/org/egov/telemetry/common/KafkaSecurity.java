package org.egov.telemetry.common;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Kafka client security settings from environment variables, shared by every Kafka client in both services
 * (streams, consumer, producer, admin). Without any of these variables the clients connect in plain text, as before.
 *
 * <ul>
 *   <li>KAFKA_SECURITY_PROTOCOL: PLAINTEXT (default), SSL, SASL_PLAINTEXT or SASL_SSL</li>
 *   <li>KAFKA_SASL_MECHANISM: PLAIN, SCRAM-SHA-256 or SCRAM-SHA-512 (with a SASL protocol)</li>
 *   <li>KAFKA_SASL_USERNAME, KAFKA_SASL_PASSWORD: the service account (with a SASL protocol)</li>
 *   <li>KAFKA_SSL_TRUSTSTORE_LOCATION, KAFKA_SSL_TRUSTSTORE_PASSWORD, KAFKA_SSL_TRUSTSTORE_TYPE: the broker's CA
 *       (with SSL or SASL_SSL; optional when the broker's certificate is publicly trusted)</li>
 * </ul>
 * A wrong combination stops the service at start-up with a message naming the variable.
 */
public final class KafkaSecurity {

    private static final Set<String> PROTOCOLS = Set.of("PLAINTEXT", "SSL", "SASL_PLAINTEXT", "SASL_SSL");
    private static final Map<String, String> LOGIN_MODULES = Map.of(
            "PLAIN", "org.apache.kafka.common.security.plain.PlainLoginModule",
            "SCRAM-SHA-256", "org.apache.kafka.common.security.scram.ScramLoginModule",
            "SCRAM-SHA-512", "org.apache.kafka.common.security.scram.ScramLoginModule");

    private KafkaSecurity() {
    }

    /** Settings from the process environment. */
    public static Map<String, Object> fromEnvironment() {
        return from(System::getenv);
    }

    /** Settings from any variable lookup (used by the tests). */
    public static Map<String, Object> from(Function<String, String> env) {
        Map<String, Object> p = new LinkedHashMap<>();
        String protocol = value(env, "KAFKA_SECURITY_PROTOCOL", "PLAINTEXT").toUpperCase(Locale.ROOT);
        if (!PROTOCOLS.contains(protocol)) {
            throw new IllegalArgumentException("KAFKA_SECURITY_PROTOCOL must be one of " + PROTOCOLS + ", got "
                    + protocol);
        }
        if (!protocol.equals("PLAINTEXT")) {
            p.put("security.protocol", protocol);
        }
        if (protocol.startsWith("SASL")) {
            String mechanism = value(env, "KAFKA_SASL_MECHANISM", "").toUpperCase(Locale.ROOT);
            String module = LOGIN_MODULES.get(mechanism);
            if (module == null) {
                throw new IllegalArgumentException("KAFKA_SASL_MECHANISM must be one of " + LOGIN_MODULES.keySet()
                        + " when KAFKA_SECURITY_PROTOCOL is " + protocol);
            }
            String user = value(env, "KAFKA_SASL_USERNAME", "");
            String password = value(env, "KAFKA_SASL_PASSWORD", "");
            if (user.isEmpty() || password.isEmpty()) {
                throw new IllegalArgumentException("KAFKA_SASL_USERNAME and KAFKA_SASL_PASSWORD are required when "
                        + "KAFKA_SECURITY_PROTOCOL is " + protocol);
            }
            p.put("sasl.mechanism", mechanism);
            p.put("sasl.jaas.config", module + " required username=\"" + quote(user) + "\" password=\""
                    + quote(password) + "\";");
        }
        if (protocol.endsWith("SSL")) {
            String store = value(env, "KAFKA_SSL_TRUSTSTORE_LOCATION", "");
            if (!store.isEmpty()) {
                p.put("ssl.truststore.location", store);
                p.put("ssl.truststore.type", value(env, "KAFKA_SSL_TRUSTSTORE_TYPE", "PKCS12"));
                String pass = value(env, "KAFKA_SSL_TRUSTSTORE_PASSWORD", "");
                if (!pass.isEmpty()) {
                    p.put("ssl.truststore.password", pass);
                }
            }
        }
        return p;
    }

    /** For logs: the settings with the JAAS line and passwords hidden. */
    public static String describe(Map<String, Object> p) {
        Map<String, Object> safe = new LinkedHashMap<>(p);
        safe.computeIfPresent("sasl.jaas.config", (k, v) -> "(set)");
        safe.computeIfPresent("ssl.truststore.password", (k, v) -> "(set)");
        return safe.isEmpty() ? "PLAINTEXT" : safe.toString();
    }

    private static String value(Function<String, String> env, String name, String fallback) {
        String v = env.apply(name);
        return v == null || v.isBlank() ? fallback : v.trim();
    }

    private static String quote(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
