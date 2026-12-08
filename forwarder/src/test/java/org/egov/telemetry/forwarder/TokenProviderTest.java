package org.egov.telemetry.forwarder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Client-credentials token: fetched with ID + secret, kept until shortly before expiry, renewed when rejected. */
class TokenProviderTest {

    HttpServer server;
    final AtomicInteger issued = new AtomicInteger();
    final List<String> authHeaders = new ArrayList<>();
    final List<String> bodies = new ArrayList<>();
    volatile int status = 200;
    volatile int ttl = 300;
    ForwarderSettings s;
    TokenProvider tokens;

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/realms/demo/protocol/openid-connect/token", ex -> {
            authHeaders.add(ex.getRequestHeaders().getFirst("Authorization"));
            bodies.add(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String body = status == 200
                    ? "{\"access_token\":\"tok-" + issued.incrementAndGet() + "\",\"expires_in\":" + ttl + ",\"token_type\":\"Bearer\"}"
                    : "{\"error\":\"unauthorized_client\"}";
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(status, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.start();
        s = new ForwarderSettings();
        s.authTokenUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/realms/demo/protocol/openid-connect/token";
        s.authClientId = "partner-1-telemetry";
        s.authClientSecret = "s3cret";
        tokens = new TokenProvider(s);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void offWhenNoTokenUrl() {
        s.authTokenUrl = "";
        assertFalse(tokens.enabled());
    }

    @Test
    void fetchesWithClientCredentialsAndReusesTheToken() {
        assertTrue(tokens.enabled());
        assertEquals("tok-1", tokens.token());
        assertEquals("tok-1", tokens.token());
        assertEquals(1, issued.get());
        String expected = "Basic " + Base64.getEncoder().encodeToString("partner-1-telemetry:s3cret".getBytes(StandardCharsets.UTF_8));
        assertEquals(expected, authHeaders.get(0));
        assertEquals("grant_type=client_credentials", bodies.get(0));
    }

    @Test
    void renewsShortlyBeforeExpiry() {
        Instant t0 = Instant.parse("2026-10-15T10:00:00Z");
        tokens.useClock(Clock.fixed(t0, ZoneOffset.UTC));
        assertEquals("tok-1", tokens.token());
        tokens.useClock(Clock.fixed(t0.plusSeconds(300).minus(TokenProvider.RENEW_EARLY).minusSeconds(1), ZoneOffset.UTC));
        assertEquals("tok-1", tokens.token());
        tokens.useClock(Clock.fixed(t0.plusSeconds(300).minus(TokenProvider.RENEW_EARLY), ZoneOffset.UTC));
        assertEquals("tok-2", tokens.token());
    }

    @Test
    void shortLivedTokenIsKeptForHalfItsLife() {
        Instant t0 = Instant.parse("2026-10-15T10:00:00Z");
        tokens.useClock(Clock.fixed(t0, ZoneOffset.UTC));
        ttl = 20;
        assertEquals("tok-1", tokens.token());
        tokens.useClock(Clock.fixed(t0.plusSeconds(9), ZoneOffset.UTC));
        assertEquals("tok-1", tokens.token());
        tokens.useClock(Clock.fixed(t0.plusSeconds(10), ZoneOffset.UTC));
        assertEquals("tok-2", tokens.token());
    }

    @Test
    void rejectedTokenIsReplaced() {
        String first = tokens.token();
        tokens.invalidate();
        assertNotEquals(first, tokens.token());
        assertEquals(2, issued.get());
    }

    @Test
    void wrongSecretGivesNoTokenSoTheEventIsRetried() {
        status = 401;
        assertNull(tokens.token());
    }
}
