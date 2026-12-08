package org.egov.telemetry.cleaner;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import jakarta.annotation.PostConstruct;
import org.egov.telemetry.common.KafkaSecurity;
import org.egov.telemetry.common.SettingsCheck;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** All settings come from environment variables. */
@Component
public class TelemetrySettings {

    @Value("${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}") public String bootstrapServers;
    @Value("${TELEMETRY_ENABLED:true}") public boolean enabled;
    @Value("${TELEMETRY_TOPIC_CERTIFICATE:certificate-lifecycle-events}") public String topicCertificate;
    @Value("${TELEMETRY_TOPIC_PAYMENT:billing-create-payment}") public String topicPayment;
    @Value("${TELEMETRY_TOPIC_ACCOUNT:}") public String topicAccount;
    @Value("${TELEMETRY_TOPIC_OUT:digit-product-telemetry}") public String topicOut;
    @Value("${TELEMETRY_INSTANCE_ID:}") public String instanceId;
    @Value("${TELEMETRY_PARTNER_ID:}") public String partnerId;
    @Value("${TELEMETRY_ENVIRONMENT:}") public String environment;
    @Value("${TELEMETRY_PRODUCT_VERSION:unknown}") public String productVersion;
    @Value("${TELEMETRY_INSTANCE_SECRET:}") public String instanceSecret;
    @Value("${TELEMETRY_LICENCE_BUSINESS_SERVICES:}") public String licenceBusinessServices;
    /**
     * Matching mode only (licence list empty): how long a payment whose application the cleaner has not seen yet waits for
     * that application's next lifecycle message before it is treated as another product's payment and dropped. The licence
     * service moves an application within seconds of a settled payment, so this only needs to cover that delay and start-up
     * catch-up.
     */
    @Value("${TELEMETRY_PAYMENT_MATCH_WAIT_MINUTES:10}") public long paymentMatchWaitMinutes;
    @Value("${TELEMETRY_STATE_DIR:${java.io.tmpdir}/digit-telemetry-cleaner}") public String stateDir;
    @Value("${TELEMETRY_APPLICATION_ID:digit-telemetry-cleaner}") public String applicationId;

    /** The topics in an optional setting, comma-separated. Empty means none are read. */
    static List<String> topics(String setting) {
        return setting == null ? List.of()
                : Arrays.stream(setting.split(",")).map(String::trim).filter(t -> !t.isEmpty()).toList();
    }

    /** Stops start-up with every problem listed (an install with a missing or wrong value never runs). */
    @PostConstruct
    void validate() {
        SettingsCheck c = new SettingsCheck("Telemetry cleaner")
                .required("KAFKA_BOOTSTRAP_SERVERS", bootstrapServers)
                .required("TELEMETRY_PARTNER_ID", partnerId).id("TELEMETRY_PARTNER_ID", partnerId)
                .required("TELEMETRY_INSTANCE_ID", instanceId).id("TELEMETRY_INSTANCE_ID", instanceId)
                .required("TELEMETRY_ENVIRONMENT", environment).environment("TELEMETRY_ENVIRONMENT", environment)
                .maxLength("TELEMETRY_PRODUCT_VERSION", productVersion, 64)
                .required("TELEMETRY_INSTANCE_SECRET", instanceSecret)
                .required("TELEMETRY_TOPIC_CERTIFICATE", topicCertificate)
                .required("TELEMETRY_TOPIC_PAYMENT", topicPayment)
                .required("TELEMETRY_TOPIC_OUT", topicOut)
                .required("TELEMETRY_APPLICATION_ID", applicationId)
                .that(paymentMatchWaitMinutes >= 1 && paymentMatchWaitMinutes <= 1440,
                        "TELEMETRY_PAYMENT_MATCH_WAIT_MINUTES must be between 1 and 1440");
        try {
            KafkaSecurity.fromEnvironment();
        } catch (IllegalArgumentException e) {
            c.that(false, e.getMessage());
        }
        c.done();
    }

    /**
     * Empty licence list = matching mode: a payment counts only if its bill's consumer code is a licence application this
     * cleaner has seen on the licence service's own topic (the same test the licence service applies). No list of codes,
     * and another product's payments never leave the cluster.
     */
    public boolean matchPayments() {
        return licenceCodes().isEmpty();
    }

    /**
     * The Kafka Streams group name. Matching mode has a different layout from list mode, and the two cannot share a group: in a
     * rolling update the old pod is still in the group and the new one stops with a fatal error.
     * Its own name avoids that. It also starts from the oldest messages Kafka still holds, so the application store fills and
     * recent payments are recovered; events sent again keep their ids, and the figures count each id once.
     */
    public String streamsApplicationId() {
        return matchPayments() ? applicationId + "-matching" : applicationId;
    }

    public Set<String> licenceCodes() {
        return Arrays.stream(licenceBusinessServices.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }
}
