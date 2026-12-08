package org.egov.telemetry.cleaner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import java.util.Properties;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.KeyValue;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.TestInputTopic;
import org.apache.kafka.streams.TestOutputTopic;
import org.apache.kafka.streams.TopologyTestDriver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Matching mode (licence list empty): a payment is sent only if its bill's consumer code is a licence
 * application in the same account. Real billing messages (see PaymentEventsTest); the licence
 * messages use the same application numbers. A bill for another product (WATER_CHARGES) never leaves the cleaner.
 */
class PaymentMatchTest {

    private final ObjectMapper json = new ObjectMapper();
    private TelemetrySettings s;
    private EventMapper mapper;
    private TopologyTestDriver driver;
    private TestInputTopic<String, String> certificates;
    private TestInputTopic<String, String> payments;
    private TestOutputTopic<String, String> out;

    @BeforeEach
    void setUp() {
        s = CleanerTopologyTest.settings();
        s.licenceBusinessServices = "";
        s.paymentMatchWaitMinutes = 10;
        mapper = new EventMapper(s);
        Properties p = new Properties();
        p.put(StreamsConfig.APPLICATION_ID_CONFIG, "test");
        p.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "dummy:9092");
        driver = new TopologyTestDriver(CleanerTopology.build(s, mapper), p);
        certificates = driver.createInputTopic(s.topicCertificate, new StringSerializer(), new StringSerializer());
        payments = driver.createInputTopic(s.topicPayment, new StringSerializer(), new StringSerializer());
        out = driver.createOutputTopic(s.topicOut, new StringDeserializer(), new StringDeserializer());
    }

    @AfterEach
    void tearDown() {
        driver.close();
    }

    private static String applied(String account, String applicationNumber, long ts) {
        return "{\"event\":\"CERTIFICATE_APPLIED\",\"tenantId\":\"" + account + "\",\"certificateTypeCode\":\"TRADE_LICENSE\","
                + "\"certificateId\":\"c-" + applicationNumber + "\",\"applicationNumber\":\"" + applicationNumber + "\","
                + "\"status\":\"IN_PROGRESS\",\"ts\":" + ts + "}";
    }

    private static String movedByPayment(String account, String applicationNumber, long ts) {
        return "{\"event\":\"CERTIFICATE_TRANSITIONED\",\"tenantId\":\"" + account + "\",\"certificateTypeCode\":\"TRADE_LICENSE\","
                + "\"certificateId\":\"c-" + applicationNumber + "\",\"applicationNumber\":\"" + applicationNumber + "\","
                + "\"status\":\"IN_PROGRESS\",\"userId\":\"kafka-consumer\",\"ts\":" + ts + "}";
    }

    private List<KeyValue<String, String>> paymentEvents() {
        return out.readKeyValuesToList().stream().filter(kv -> kv.value.contains("\"payment_")).toList();
    }

    private long waiting() {
        return driver.getKeyValueStore(PaymentMatcher.WAITING_STORE).approximateNumEntries();
    }

    private long stat(java.util.concurrent.atomic.AtomicLong a) {
        return a.get();
    }

    @Test
    void paymentForAKnownLicenceApplicationIsSentKeyedByAccount() throws Exception {
        certificates.pipeInput(applied("KITTEST02", "APP-CASH-202858", 1000));
        payments.pipeInput(null, PaymentEventsTest.CASH);
        List<KeyValue<String, String>> events = paymentEvents();
        assertEquals(1, events.size());
        assertEquals("KITTEST02", events.get(0).key);
        JsonNode e = json.readTree(events.get(0).value);
        assertEquals("payment_completed", e.path("event").asText());
        assertEquals("offline", e.path("properties").path("payment_mode").asText());
        assertEquals(1, stat(mapper.paymentsMatched));
        assertEquals(0, waiting());
    }

    @Test
    void otherProductsBillInTheSamePaymentNeverLeaves() {
        certificates.pipeInput(applied("KITTEST02", "APP-MULTI-L-202858", 1000));
        payments.pipeInput(null, PaymentEventsTest.TWO_BILLS);
        List<KeyValue<String, String>> events = paymentEvents();
        assertEquals(1, events.size());
        assertTrue(events.get(0).value.contains("TRADE_LICENSE"));
        assertEquals(1, waiting(), "the water bill waits");
        driver.advanceWallClockTime(Duration.ofMinutes(11));
        assertEquals(0, paymentEvents().size(), "and is never sent");
        assertEquals(0, waiting());
        assertEquals(1, stat(mapper.paymentsNotLicence));
        for (String leak : List.of("Test Payer", "+254", "payer@", "BILL-", "RCPT-", "APP-", "local-citizen", "WATER")) {
            assertFalse(events.toString().contains(leak), "cleaned event must not contain " + leak);
        }
    }

    @Test
    void paymentReadBeforeItsApplicationIsReleasedWhenTheLicenceServiceMovesIt() {
        payments.pipeInput(null, PaymentEventsTest.ONLINE);
        assertEquals(0, paymentEvents().size());
        assertEquals(1, waiting());
        driver.advanceWallClockTime(Duration.ofMinutes(3));
        certificates.pipeInput(movedByPayment("KITTEST02", "APP-ONLINE-202858", 9000));
        List<KeyValue<String, String>> events = paymentEvents();
        assertEquals(1, events.size());
        assertTrue(events.get(0).value.contains("\"online\""));
        assertEquals(0, waiting());
        driver.advanceWallClockTime(Duration.ofMinutes(20));
        assertEquals(0, stat(mapper.paymentsNotLicence));
    }

    @Test
    void sameApplicationNumberInAnotherAccountDoesNotMatch() {
        certificates.pipeInput(applied("OTHERACC", "APP-CASH-202858", 1000));
        payments.pipeInput(null, PaymentEventsTest.CASH);
        assertEquals(0, paymentEvents().size());
        driver.advanceWallClockTime(Duration.ofMinutes(11));
        assertEquals(1, stat(mapper.paymentsNotLicence));
    }

    @Test
    void sameNumberButAnotherServicesBillDoesNotMatch() {
        // Another product's bill (code FOC) can carry a number that licence services in that account also use.
        certificates.pipeInput(applied("KITTEST02", "APP-CASH-202858", 1000));
        payments.pipeInput(null, PaymentEventsTest.CASH.replace("TRADE_LICENSE", "FOC"));
        assertEquals(0, paymentEvents().size());
        assertEquals(1, waiting());
        driver.advanceWallClockTime(Duration.ofMinutes(11));
        assertEquals(1, stat(mapper.paymentsNotLicence));
    }

    @Test
    void aRenewalBillMatchesItsService() {
        certificates.pipeInput(applied("KITTEST02", "APP-CASH-202858", 1000));
        payments.pipeInput(null, PaymentEventsTest.CASH.replace("TRADE_LICENSE", "TRADE_LICENSE_RENEWAL"));
        assertEquals(1, paymentEvents().size());
    }

    @Test
    void reReadPaymentWaitsOnceAndIsSentOnce() {
        payments.pipeInput(null, PaymentEventsTest.CASH);
        payments.pipeInput(null, PaymentEventsTest.CASH);
        assertEquals(1, waiting());
        certificates.pipeInput(applied("KITTEST02", "APP-CASH-202858", 1000));
        assertEquals(1, paymentEvents().size());
    }

    @Test
    void writtenCountsOnlyWhatIsSent() {
        certificates.pipeInput(applied("KITTEST02", "APP-CASH-202858", 1000));
        payments.pipeInput(null, PaymentEventsTest.CASH);
        payments.pipeInput(null, PaymentEventsTest.ONLINE); // application never seen
        driver.advanceWallClockTime(Duration.ofMinutes(11));
        assertEquals(2, stat(mapper.written), "the application event and one payment");
        assertEquals(1, stat(mapper.paymentsNotLicence));
    }

    @Test
    void listModeStaysStatelessWithNoInternalTopics() {
        TelemetrySettings list = CleanerTopologyTest.settings();
        list.licenceBusinessServices = "TRADE_LICENSE";
        String described = CleanerTopology.build(list, new EventMapper(list)).describe().toString();
        assertFalse(described.contains("repartition"));
        assertFalse(described.contains("payment-matcher"));
        String matching = CleanerTopology.build(s, new EventMapper(s)).describe().toString();
        assertTrue(matching.contains("payment-match-repartition"));
    }
}
