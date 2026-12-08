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
import org.apache.kafka.streams.TestOutputTopic;
import org.apache.kafka.streams.TopologyTestDriver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Account events, using messages captured word for word from a running account service
 * (test data only).
 */
class AccountEventsTest {

    static final String CREATE = "{\"traceId\":\"984a646f577e5aa89a19d868d38865ff\",\"data\":{\"tenantId\":"
            + "\"35698018-1d36-4f89-9a4a-ff08a6976f08\",\"name\":\"kittest01\",\"tenantCode\":\"KITTEST01\","
            + "\"email\":\"admin@kittest01.local\"},\"eventTime\":1792828706203,\"tenantId\":\"KITTEST01\","
            + "\"eventType\":\"CREATE\",\"userId\":\"admin\"}";
    static final String DEACTIVATE = "{\"traceId\":\"abf4d810019ba800f80278f99022191d\",\"data\":{\"tenantId\":"
            + "\"35698018-1d36-4f89-9a4a-ff08a6976f08\",\"tenantCode\":\"KITTEST01\",\"isActive\":false},"
            + "\"eventTime\":1792828770087,\"tenantId\":\"KITTEST01\",\"eventType\":\"UPDATE\",\"userId\":null}";
    static final String DELETE = "{\"traceId\":\"71b271ca4617b4b0befab870475dd9b7\",\"data\":{\"tenantId\":"
            + "\"ed6dbef3-6a30-4b10-a721-1b605943fe77\",\"tenantCode\":\"KITTEST03\"},\"eventTime\":1792828808228,"
            + "\"tenantId\":\"KITTEST03\",\"eventType\":\"DELETE\",\"userId\":\"admin\"}";
    static final String MIGRATION = "{\"tenantId\":\"KITTEST01\"}";

    private final ObjectMapper json = new ObjectMapper();
    private TopologyTestDriver driver;
    private TestOutputTopic<String, String> out;

    @BeforeEach
    void setUp() {
        TelemetrySettings s = CleanerTopologyTest.settings();
        s.topicAccount = "account-create-tenant, account-update-tenant,account-delete-tenant";
        Properties p = new Properties();
        p.put(StreamsConfig.APPLICATION_ID_CONFIG, "test");
        p.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "dummy:9092");
        driver = new TopologyTestDriver(CleanerTopology.build(s, new EventMapper(s)), p);
        out = driver.createOutputTopic(s.topicOut, new StringDeserializer(), new StringDeserializer());
    }

    @AfterEach
    void tearDown() {
        driver.close();
    }

    private void send(String topic, String value) {
        driver.createInputTopic(topic, new StringSerializer(), new StringSerializer()).pipeInput(null, value);
    }

    @Test
    void readsAllThreeTopicsAsListedInOneSetting() throws Exception {
        send("account-create-tenant", CREATE);
        send("account-update-tenant", DEACTIVATE);
        send("account-delete-tenant", DELETE);
        List<JsonNode> events = out.readValuesToList().stream().map(this::parse).toList();
        assertEquals(List.of("account_created", "account_status_changed", "account_deleted"),
                events.stream().map(e -> e.path("event").asText()).toList());
        assertEquals("KITTEST01", events.get(0).path("properties").path("account_id").asText());
        assertFalse(events.get(1).path("properties").path("is_active").asBoolean(true));
        assertEquals("KITTEST03", events.get(2).path("properties").path("account_id").asText());
        assertEquals("2026-10-24T07:58:26.203Z", events.get(0).path("timestamp").asText());
    }

    @Test
    void keepsNoNameEmailUserOrInternalId() {
        send("account-create-tenant", CREATE);
        String event = out.readValue();
        for (String leak : List.of("kittest01", "admin@", "35698018", "traceId", "984a646f", "userId")) {
            assertFalse(event.contains(leak), "cleaned event must not contain " + leak);
        }
    }

    @Test
    void sameMessageTwiceGivesTheSameEventId() throws Exception {
        send("account-update-tenant", DEACTIVATE);
        send("account-update-tenant", DEACTIVATE);
        List<String> ids = out.readValuesToList().stream().map(v -> parse(v).path("uuid").asText()).toList();
        assertEquals(2, ids.size());
        assertEquals(ids.get(0), ids.get(1));
    }

    @Test
    void migrationAndUnknownMessagesAreSkipped() {
        send("account-create-tenant", MIGRATION);
        send("account-update-tenant", "{\"eventType\":\"UPDATE\",\"tenantId\":\"KITTEST01\",\"eventTime\":1,\"data\":{}}");
        assertTrue(out.isEmpty());
    }

    private JsonNode parse(String v) {
        try {
            return json.readTree(v);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
