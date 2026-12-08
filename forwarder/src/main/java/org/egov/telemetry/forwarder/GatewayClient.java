package org.egov.telemetry.forwarder;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * Sends one event to {destination}/i/v0/e/, PostHog's single-event endpoint. The body is the event itself plus
 * the project key: {"api_key", "event", "distinct_id", "uuid", "timestamp", "properties"}.
 */
@Component
public class GatewayClient {

    public record Result(int status, long retryAfterMs) {
        boolean accepted() {
            return status >= 200 && status < 300;
        }
    }

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ForwarderSettings s;
    private final TokenProvider tokens;

    public GatewayClient(ForwarderSettings s, TokenProvider tokens) {
        this.s = s;
        this.tokens = tokens;
    }

    /** Returns the HTTP result, or status -1 on a network error or timeout. */
    public Result send(String event) {
        try {
            ObjectNode body = (ObjectNode) json.readTree(event);
            body.put("api_key", s.projectKey);
            HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(s.destinationUrl.replaceAll("/+$", "") + "/i/v0/e/"))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString()));
            if (tokens != null && tokens.enabled()) {
                String token = tokens.token();
                if (token == null) {
                    return new Result(401, 0); // no token: retry later, never dead-letter
                }
                req.header("Authorization", "Bearer " + token);
            } else if (s.destinationAuth != null && !s.destinationAuth.isBlank()) {
                req.header("Authorization", s.destinationAuth);
            }
            HttpResponse<Void> resp = http.send(req.build(), HttpResponse.BodyHandlers.discarding());
            if (resp.statusCode() == 401 && tokens != null && tokens.enabled()) {
                tokens.invalidate(); // rejected or expired: the next attempt fetches a new token
            }
            long retryAfter = resp.headers().firstValue("Retry-After").map(v -> {
                try {
                    return Long.parseLong(v.trim()) * 1000L;
                } catch (NumberFormatException e) {
                    return 0L;
                }
            }).orElse(0L);
            return new Result(resp.statusCode(), retryAfter);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(-1, 0);
        } catch (Exception e) {
            return new Result(-1, 0);
        }
    }
}
