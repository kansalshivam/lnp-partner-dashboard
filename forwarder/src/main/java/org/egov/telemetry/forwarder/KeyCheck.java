package org.egov.telemetry.forwarder;

import jakarta.annotation.PostConstruct;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Checks the PostHog project key once at start-up (PostHog's capture endpoint answers 200 to a wrong
 * key and silently drops the events, so a wrong key would otherwise lose everything unnoticed).
 * <p>
 * Uses PostHog's /flags endpoint, which does reject a wrong key (401) and stores no events.
 * <ul>
 *   <li>401: the key is wrong; the service does not start.</li>
 *   <li>200: fine.</li>
 *   <li>Anything else (network error, 404 because the gateway doesn't pass /flags on, 5xx): can't tell; a warning
 *       is logged and the service starts (delivery problems are handled by the retry topics).</li>
 * </ul>
 * Switched off with TELEMETRY_KEY_CHECK=false.
 */
@Component
public class KeyCheck {

    private static final Logger log = LoggerFactory.getLogger(KeyCheck.class);

    public static class WrongProjectKeyException extends IllegalStateException {
        public WrongProjectKeyException(String message) {
            super(message);
        }
    }

    private final ForwarderSettings s;
    private final TokenProvider tokens;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public KeyCheck(ForwarderSettings s, TokenProvider tokens) {
        this.s = s;
        this.tokens = tokens;
    }

    @PostConstruct
    void checkAtStartUp() {
        if (s.enabled && s.keyCheck) {
            check();
        }
    }

    /** Returns the HTTP status seen (-1 if the check could not be made); throws when the key is wrong. */
    public int check() {
        int status;
        try {
            String body = "{\"api_key\":\"" + s.projectKey.replace("\"", "") + "\",\"distinct_id\":\"instance:" + s.instanceId + "\"}";
            HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(s.destinationUrl.replaceAll("/+$", "") + "/flags/?v=2"))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
            if (tokens != null && tokens.enabled()) {
                String token = tokens.token();
                if (token != null) {
                    req.header("Authorization", "Bearer " + token);
                }
            }
            status = http.send(req.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            status = -1;
        } catch (Exception e) {
            status = -1;
        }
        if (status == 401) {
            // A 401 can come from PostHog (wrong key) or from the gateway in front of it (missing or refused login);
            // the forwarder cannot tell them apart, so the message names both.
            String login = tokens != null && tokens.enabled()
                    ? "the gateway refused this service's login (check TELEMETRY_AUTH_CLIENT_ID / _CLIENT_SECRET)"
                    : "the gateway requires a login and none is set (TELEMETRY_AUTH_TOKEN_URL is empty)";
            throw new WrongProjectKeyException("HTTP 401 on /flags: either PostHog rejected TELEMETRY_PROJECT_KEY, or "
                    + login + ". Events sent with a wrong key are silently dropped, so the forwarder does not start.");
        }
        if (status != 200) {
            log.warn("Could not check TELEMETRY_PROJECT_KEY (status {}); starting anyway", status);
        }
        return status;
    }
}
