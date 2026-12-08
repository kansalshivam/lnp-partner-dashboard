package org.egov.telemetry.forwarder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * OAuth2 client-credentials token for the gateway in front of PostHog (client ID and secret issued by
 * Keycloak). Off when TELEMETRY_AUTH_TOKEN_URL is empty.
 * <p>
 * The token is fetched with the client ID and secret (HTTP Basic, as Keycloak accepts for confidential clients),
 * kept until shortly before it expires, and dropped when the gateway answers 401, so the next attempt fetches a new one.
 */
@Component
public class TokenProvider {

    private static final Logger log = LoggerFactory.getLogger(TokenProvider.class);
    /** Renew this long before the token's own expiry (or halfway through a shorter life), so it never expires in flight. */
    static final Duration RENEW_EARLY = Duration.ofSeconds(30);

    private final ForwarderSettings s;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private Clock clock = Clock.systemUTC();

    private String token;
    private Instant expiresAt = Instant.EPOCH;
    private Instant renewAt = Instant.EPOCH;
    public long tokensFetched;

    public TokenProvider(ForwarderSettings s) {
        this.s = s;
    }

    void useClock(Clock clock) {
        this.clock = clock;
    }

    public boolean enabled() {
        return s.authTokenUrl != null && !s.authTokenUrl.isBlank();
    }

    /** A valid access token, or null when none could be obtained (the caller retries later). */
    public synchronized String token() {
        if (token != null && clock.instant().isBefore(renewAt)) {
            return token;
        }
        return fetch();
    }

    /** The gateway rejected the token: forget it so the next call fetches a new one. */
    public synchronized void invalidate() {
        token = null;
        expiresAt = Instant.EPOCH;
        renewAt = Instant.EPOCH;
    }

    String fetch() {
        try {
            String basic = Base64.getEncoder().encodeToString(
                    (enc(s.authClientId) + ":" + enc(s.authClientSecret)).getBytes(StandardCharsets.UTF_8));
            String form = "grant_type=client_credentials"
                    + (s.authScope == null || s.authScope.isBlank() ? "" : "&scope=" + enc(s.authScope));
            HttpRequest req = HttpRequest.newBuilder(URI.create(s.authTokenUrl))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Authorization", "Basic " + basic)
                    .POST(HttpRequest.BodyPublishers.ofString(form))
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                log.error("Token request refused (HTTP {}): check TELEMETRY_AUTH_CLIENT_ID / _SECRET", resp.statusCode());
                invalidate();
                return null;
            }
            JsonNode body = json.readTree(resp.body());
            token = body.path("access_token").asText(null);
            long ttl = body.path("expires_in").asLong(60);
            Instant now = clock.instant();
            expiresAt = now.plusSeconds(ttl);
            Duration early = RENEW_EARLY.compareTo(Duration.ofSeconds(ttl / 2)) < 0 ? RENEW_EARLY : Duration.ofSeconds(ttl / 2);
            renewAt = expiresAt.minus(early);
            tokensFetched++;
            return token;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.warn("Token request failed: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    private static String enc(String v) {
        return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8);
    }
}
