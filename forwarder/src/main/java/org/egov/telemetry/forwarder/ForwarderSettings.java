package org.egov.telemetry.forwarder;

import jakarta.annotation.PostConstruct;
import org.egov.telemetry.common.KafkaSecurity;
import org.egov.telemetry.common.SettingsCheck;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** All settings come from environment variables. */
@Component
public class ForwarderSettings {

    @Value("${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}") public String bootstrapServers;
    @Value("${TELEMETRY_ENABLED:true}") public boolean enabled;
    @Value("${TELEMETRY_TOPIC_OUT:digit-product-telemetry}") public String topicIn;
    @Value("${TELEMETRY_GROUP_ID:digit-telemetry-forwarder}") public String groupId;
    @Value("${TELEMETRY_DESTINATION_URL:}") public String destinationUrl;
    @Value("${TELEMETRY_PROJECT_KEY:}") public String projectKey;
    @Value("${TELEMETRY_DESTINATION_AUTH:}") public String destinationAuth;
    /** Keycloak (or other OAuth2) token address; empty = no token login (e.g. straight to PostHog). */
    @Value("${TELEMETRY_AUTH_TOKEN_URL:}") public String authTokenUrl;
    @Value("${TELEMETRY_AUTH_CLIENT_ID:}") public String authClientId;
    @Value("${TELEMETRY_AUTH_CLIENT_SECRET:}") public String authClientSecret;
    @Value("${TELEMETRY_AUTH_SCOPE:}") public String authScope;
    /** Check the PostHog project key at start-up (a wrong key is otherwise accepted and silently dropped). */
    @Value("${TELEMETRY_KEY_CHECK:true}") public boolean keyCheck;
    @Value("${TELEMETRY_INSTANCE_ID:}") public String instanceId;
    @Value("${TELEMETRY_PARTNER_ID:}") public String partnerId;
    @Value("${TELEMETRY_ENVIRONMENT:}") public String environment;
    @Value("${TELEMETRY_PRODUCT_VERSION:unknown}") public String productVersion;
    /**
     * Delays before each retry, in milliseconds, comma-separated; one retry topic per delay, then the dead-letter
     * topic. Default: 5 min, 1 h, 2 h, 10 h.
     */
    @Value("${TELEMETRY_RETRY_SCHEDULE_MS:}") public String retrySchedule;
    /** Longest wait honoured from a 429 Retry-After header before handing the event to the retry topics. */
    @Value("${TELEMETRY_RETRY_MAX_WAIT_MS:300000}") public long retryMaxWaitMs;
    @Value("${TELEMETRY_HEARTBEAT_MS:300000}") public long heartbeatMs;

    /** Used when TELEMETRY_RETRY_SCHEDULE_MS is empty. */
    public static final String DEFAULT_RETRY_SCHEDULE = "300000,3600000,7200000,36000000";

    public long[] retryScheduleMs() {
        String v = retrySchedule == null || retrySchedule.isBlank() ? DEFAULT_RETRY_SCHEDULE : retrySchedule;
        return java.util.Arrays.stream(v.split(",")).map(String::trim).filter(x -> !x.isEmpty())
                .mapToLong(Long::parseLong).toArray();
    }

    /** Stops start-up with every problem listed (an install with a missing or wrong value never runs). */
    @PostConstruct
    void validate() {
        SettingsCheck c = new SettingsCheck("Telemetry forwarder")
                .required("KAFKA_BOOTSTRAP_SERVERS", bootstrapServers)
                .required("TELEMETRY_TOPIC_OUT", topicIn)
                .required("TELEMETRY_GROUP_ID", groupId)
                .required("TELEMETRY_DESTINATION_URL", destinationUrl)
                .that(destinationUrl == null || destinationUrl.isBlank() || destinationUrl.startsWith("http://")
                        || destinationUrl.startsWith("https://"), "TELEMETRY_DESTINATION_URL must start with http:// or https://")
                .required("TELEMETRY_PROJECT_KEY", projectKey)
                .required("TELEMETRY_PARTNER_ID", partnerId).id("TELEMETRY_PARTNER_ID", partnerId)
                .required("TELEMETRY_INSTANCE_ID", instanceId).id("TELEMETRY_INSTANCE_ID", instanceId)
                .required("TELEMETRY_ENVIRONMENT", environment).environment("TELEMETRY_ENVIRONMENT", environment)
                .maxLength("TELEMETRY_PRODUCT_VERSION", productVersion, 64)
                .that(heartbeatMs > 0, "TELEMETRY_HEARTBEAT_MS must be greater than 0")
                .that(retryMaxWaitMs >= 0, "TELEMETRY_RETRY_MAX_WAIT_MS must not be negative");
        try {
            long[] steps = retryScheduleMs();
            c.that(steps.length > 0 && java.util.Arrays.stream(steps).allMatch(x -> x > 0),
                    "TELEMETRY_RETRY_SCHEDULE_MS must be positive delays in milliseconds, comma-separated");
        } catch (NumberFormatException e) {
            c.that(false, "TELEMETRY_RETRY_SCHEDULE_MS must be numbers in milliseconds, comma-separated, got '"
                    + retrySchedule + "'");
        }
        if (authTokenUrl != null && !authTokenUrl.isBlank()) {
            c.required("TELEMETRY_AUTH_CLIENT_ID (needed with TELEMETRY_AUTH_TOKEN_URL)", authClientId)
                    .required("TELEMETRY_AUTH_CLIENT_SECRET (needed with TELEMETRY_AUTH_TOKEN_URL)", authClientSecret);
        }
        try {
            KafkaSecurity.fromEnvironment();
        } catch (IllegalArgumentException e) {
            c.that(false, e.getMessage());
        }
        c.done();
    }

    /** Dead-letter topic for events still failing after the last retry (5xx, network, credential, limits). */
    public String topicDlt() {
        return topicIn + "-dlt";
    }

    /** Dead-letter topic for events the destination rejected as invalid (400, 413); never retried. */
    public String topicDlt4xx() {
        return topicIn + "-4xx-dlt";
    }
}
