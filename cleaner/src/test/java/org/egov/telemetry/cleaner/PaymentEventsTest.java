package org.egov.telemetry.cleaner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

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

/**
 * Payments, using messages captured word for word from a running billing service
 * (test data only).
 */
class PaymentEventsTest {

    static final String CASH = read("payment-cash");
    static final String ONLINE = read("payment-online");
    static final String TWO_BILLS = read("payment-two-bills");

    /** Messages from a local test run, stored as files in src/test/resources/messages/. */
    static String read(String name) {
        try (var in = PaymentEventsTest.class.getResourceAsStream("/messages/" + name + ".json")) {
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private final ObjectMapper json = new ObjectMapper();
    private TopologyTestDriver driver;
    private TestInputTopic<String, String> payments;
    private TestOutputTopic<String, String> out;

    @BeforeEach
    void setUp() {
        TelemetrySettings s = CleanerTopologyTest.settings();
        s.licenceBusinessServices = "TRADE_LICENSE";
        Properties p = new Properties();
        p.put(StreamsConfig.APPLICATION_ID_CONFIG, "test");
        p.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "dummy:9092");
        driver = new TopologyTestDriver(CleanerTopology.build(s, new EventMapper(s)), p);
        payments = driver.createInputTopic(s.topicPayment, new StringSerializer(), new StringSerializer());
        out = driver.createOutputTopic(s.topicOut, new StringDeserializer(), new StringDeserializer());
    }

    @AfterEach
    void tearDown() {
        driver.close();
    }

    private JsonNode one(String message) throws Exception {
        payments.pipeInput(null, message);
        List<String> events = out.readValuesToList();
        assertEquals(1, events.size());
        return json.readTree(events.get(0));
    }

    @Test
    void cashPaymentIsCompletedOffline() throws Exception {
        JsonNode e = one(CASH);
        assertEquals("payment_completed", e.path("event").asText());
        assertEquals("offline", e.path("properties").path("payment_mode").asText());
        assertEquals("TRADE_LICENSE", e.path("properties").path("business_service_code").asText());
        assertEquals("KITTEST02", e.path("properties").path("account_id").asText());
    }

    @Test
    void onlinePaymentIsCompletedOnline() throws Exception {
        assertEquals("online", one(ONLINE).path("properties").path("payment_mode").asText());
    }

    @Test
    void starLetsEveryBillThroughStillWithoutPersonalData() throws Exception {
        driver.close();
        TelemetrySettings s = CleanerTopologyTest.settings();
        s.licenceBusinessServices = "*";
        Properties p = new Properties();
        p.put(StreamsConfig.APPLICATION_ID_CONFIG, "test");
        p.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "dummy:9092");
        driver = new TopologyTestDriver(CleanerTopology.build(s, new EventMapper(s)), p);
        payments = driver.createInputTopic(s.topicPayment, new StringSerializer(), new StringSerializer());
        out = driver.createOutputTopic(s.topicOut, new StringDeserializer(), new StringDeserializer());
        payments.pipeInput(null, TWO_BILLS);
        List<String> events = out.readValuesToList();
        assertEquals(2, events.size());
        for (String leak : List.of("Test Payer", "+254", "payer@", "BILL-", "RCPT-", "APP-", "local-citizen")) {
            assertFalse(events.toString().contains(leak), "cleaned event must not contain " + leak);
        }
    }

    @Test
    void oneLicenceEventFromATwoBillPaymentAndNoPersonalData() throws Exception {
        JsonNode e = one(TWO_BILLS);
        String text = e.toString();
        for (String leak : List.of("Test Payer", "+254", "payer@", "BILL-", "RCPT-", "APP-", "local-citizen")) {
            assertFalse(text.contains(leak), "cleaned event must not contain " + leak);
        }
    }
}
