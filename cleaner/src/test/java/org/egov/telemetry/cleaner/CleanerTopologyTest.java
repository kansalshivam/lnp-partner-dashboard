package org.egov.telemetry.cleaner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Properties;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.TestInputTopic;
import org.apache.kafka.streams.TestOutputTopic;
import org.apache.kafka.streams.TopologyTestDriver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests for the mapping rules and the allow-list (scenarios S1, S2, S11, S13, S14 at unit level). */
class CleanerTopologyTest {

    private final ObjectMapper json = new ObjectMapper();
    private TopologyTestDriver driver;
    private TestInputTopic<String, String> certificates;
    private TestInputTopic<String, String> payments;
    private TestOutputTopic<String, String> out;

    static TelemetrySettings settings() {
        TelemetrySettings s = new TelemetrySettings();
        s.bootstrapServers = "dummy:9092";
        s.enabled = true;
        s.topicCertificate = "certificate-lifecycle-events";
        s.topicPayment = "billing-create-payment";
        s.topicAccount = "";
        s.topicOut = "digit-product-telemetry";
        s.instanceId = "example-partner-1";
        s.partnerId = "example-partner";
        s.environment = "production";
        s.productVersion = "test";
        s.instanceSecret = "test-secret";
        s.licenceBusinessServices = "TRADE_LICENSE";
        s.applicationId = "test-cleaner";
        s.paymentMatchWaitMinutes = 10;
        return s;
    }

    @BeforeEach
    void setUp() {
        TelemetrySettings s = settings();
        Properties p = new Properties();
        p.put(StreamsConfig.APPLICATION_ID_CONFIG, "test");
        p.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "dummy:9092");
        driver = new TopologyTestDriver(CleanerTopology.build(s, new EventMapper(s)), p);
        certificates = driver.createInputTopic(s.topicCertificate, new StringSerializer(), new StringSerializer());
        payments = driver.createInputTopic(s.topicPayment, new StringSerializer(), new StringSerializer());
        out = driver.createOutputTopic(s.topicOut, new StringDeserializer(), new StringDeserializer());
    }

    @AfterEach
    void tearDown() {
        driver.close();
    }

    private static String cert(String event, String status, String certNo, String userId, long ts) {
        return "{\"event\":\"" + event + "\",\"tenantId\":\"NAIROBI\",\"certificateTypeCode\":\"TRADE_LICENSE\","
                + "\"certificateId\":\"c-1\",\"applicationNumber\":\"APP-0001\",\"certificateNumber\":"
                + (certNo == null ? "null" : "\"" + certNo + "\"") + ",\"status\":\"" + status + "\","
                + "\"action\":\"Approve\",\"userId\":" + (userId == null ? "null" : "\"" + userId + "\"")
                + ",\"ts\":" + ts + "}";
    }

    @Test
    void mapsLifecycleEvents() throws Exception {
        certificates.pipeInput(cert("CERTIFICATE_APPLIED", "IN_PROGRESS", null, null, 1000));
        certificates.pipeInput(cert("CERTIFICATE_TRANSITIONED", "IN_PROGRESS", null, "kafka-consumer", 2000));
        certificates.pipeInput(cert("CERTIFICATE_TRANSITIONED", "APPROVED", "TL-1", "officer-uuid", 3000));
        List<String> events = out.readValuesToList();
        assertEquals(3, events.size());
        assertEquals("application_submitted", json.readTree(events.get(0)).path("event").asText());
        JsonNode moved = json.readTree(events.get(1));
        assertEquals("application_status_changed", moved.path("event").asText());
        assertEquals("payment", moved.path("properties").path("moved_by").asText());
        JsonNode issued = json.readTree(events.get(2));
        assertEquals("certificate_issued", issued.path("event").asText());
        assertTrue(issued.path("properties").path("is_documents_complete").asBoolean());
        for (String e : events) {  // PostHog must not add location from the sender's IP, nor create persons
            JsonNode p = json.readTree(e).path("properties");
            assertTrue(p.path("$geoip_disable").asBoolean(), "$geoip_disable missing");
            assertFalse(p.path("$process_person_profile").asBoolean(true));
        }
    }

    @Test
    void neverWritesPersonalOrRecordFields() {
        certificates.pipeInput(cert("CERTIFICATE_TRANSITIONED", "APPROVED", "TL-1", "officer-uuid", 3000));
        String event = out.readValue();
        for (String forbidden : List.of("APP-0001", "TL-1", "officer-uuid", "Approve", "applicationNumber",
                "certificateNumber", "certificateId", "userId", "\"action\"")) {
            assertFalse(event.contains(forbidden), "leaked: " + forbidden);
        }
    }

    @Test
    void sameMessageSameId() throws Exception {
        String m = cert("CERTIFICATE_APPLIED", "IN_PROGRESS", null, null, 1000);
        certificates.pipeInput(m);
        certificates.pipeInput(m);
        List<String> events = out.readValuesToList();
        assertEquals(json.readTree(events.get(0)).path("uuid"), json.readTree(events.get(1)).path("uuid"));
    }

    @Test
    void unreadableMessageIsSkipped() {
        certificates.pipeInput("not json {");
        certificates.pipeInput(cert("CERTIFICATE_APPLIED", "IN_PROGRESS", null, null, 1000));
        assertEquals(1, out.readValuesToList().size());
    }

    @Test
    void oneEventPerLicenceBillAndOtherProductsDropped() throws Exception {
        payments.pipeInput("{\"eventType\":\"PAYMENT_CREATE\",\"tenantId\":\"NAIROBI\",\"eventTime\":5000,"
                + "\"data\":{\"id\":\"pay-1\",\"paymentStatus\":\"DEPOSITED\",\"totalAmountPaid\":500,"
                + "\"payerName\":\"Jane Doe\",\"paymentDetails\":["
                + "{\"businessServiceCode\":\"TRADE_LICENSE\",\"bill\":{\"consumerCode\":\"APP-0001\"}},"
                + "{\"businessServiceCode\":\"TRADE_LICENSE\",\"bill\":{\"consumerCode\":\"APP-0002\"}},"
                + "{\"businessServiceCode\":\"PROPERTY_TAX\",\"bill\":{\"consumerCode\":\"PT-9\"}}]}}");
        List<String> events = out.readValuesToList();
        assertEquals(2, events.size());
        JsonNode first = json.readTree(events.get(0));
        assertEquals("payment_completed", first.path("event").asText());
        assertEquals("online", first.path("properties").path("payment_mode").asText());
        for (String e : events) {
            assertFalse(e.contains("Jane"));
            assertFalse(e.contains("Amount"));
            assertFalse(e.contains("pay-1"));
            assertFalse(e.contains("APP-000"));
        }
    }
}
