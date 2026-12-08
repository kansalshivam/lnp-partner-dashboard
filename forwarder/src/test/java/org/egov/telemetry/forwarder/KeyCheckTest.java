package org.egov.telemetry.forwarder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Start-up key check: a wrong PostHog key stops the service; an unreachable check does not. */
class KeyCheckTest {

    HttpServer server;
    volatile int status = 200;
    volatile String lastBody = "";
    ForwarderSettings s;

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/flags", ex -> {
            lastBody = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            ex.sendResponseHeaders(status, -1);
            ex.close();
        });
        server.start();
        s = new ForwarderSettings();
        s.destinationUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        s.projectKey = "phc_test";
        s.instanceId = "partner-1";
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void rightKeyPasses() {
        assertEquals(200, new KeyCheck(s, null).check());
        assertTrue(lastBody.contains("\"api_key\":\"phc_test\""));
    }

    @Test
    void wrongKeyStopsTheService() {
        status = 401;
        assertThrows(KeyCheck.WrongProjectKeyException.class, () -> new KeyCheck(s, null).check());
    }

    @Test
    void a401NamesTheMissingGatewayLoginToo() {
        // A gateway that checks a login also answers 401 when no login is set, so the message names both causes.
        status = 401;
        String msg = assertThrows(KeyCheck.WrongProjectKeyException.class, () -> new KeyCheck(s, null).check()).getMessage();
        assertTrue(msg.contains("rejected TELEMETRY_PROJECT_KEY"), msg);
        assertTrue(msg.contains("TELEMETRY_AUTH_TOKEN_URL is empty"), msg);
    }

    @Test
    void checkThatCannotBeMadeDoesNotStopTheService() {
        status = 404; // e.g. the gateway does not pass /flags on
        assertEquals(404, new KeyCheck(s, null).check());
        status = 503;
        assertEquals(503, new KeyCheck(s, null).check());
        s.destinationUrl = "http://127.0.0.1:1"; // nothing listening
        assertEquals(-1, new KeyCheck(s, null).check());
    }
}
