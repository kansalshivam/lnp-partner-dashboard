package org.egov.telemetry.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class ScopeTest {

    static JwtAuthenticationToken token(Map<String, Object> claims) {
        Jwt.Builder b = Jwt.withTokenValue("t").header("alg", "none").issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60)).subject("u");
        claims.forEach(b::claim);
        return new JwtAuthenticationToken(b.build());
    }

    @Test
    void egovRoleSeesEverything() {
        Scope s = Scope.of(token(Map.of("preferred_username", "egov.analyst", "roles", List.of("egov-viewer"),
                "instances", List.of("partner-north"))), "egov-viewer");
        assertTrue(s.all());
        assertEquals(List.of(), s.narrow(null));
        assertEquals(List.of("partner-south"), s.narrow(List.of("partner-south")));
    }

    @Test
    void partnerSeesOnlyTheInstancesInTheLogin() {
        Scope s = Scope.of(token(Map.of("preferred_username", "north.admin",
                "instances", List.of("partner-north-sandbox", "partner-north"))), "egov-viewer");
        assertFalse(s.all());
        assertEquals(List.of("partner-north", "partner-north-sandbox"), s.narrow(null));
        assertEquals(List.of("partner-north"), s.narrow(List.of("partner-north")));
        assertThrows(Scope.OutOfScope.class, () -> s.narrow(List.of("partner-south")));
    }

    @Test
    void anythingThatIsNotAPlainInstanceIdNeverReachesAQuery() {
        Scope s = Scope.of(token(Map.of("instances", List.of("partner-north", "x') OR 1=1 --", "UPPER", "a"))), "egov-viewer");
        assertEquals(List.of("partner-north"), s.instances());
        assertThrows(Scope.OutOfScope.class, () -> s.narrow(List.of("partner-north') OR ('1'='1")));
        Scope egov = Scope.of(token(Map.of("roles", List.of("egov-viewer"))), "egov-viewer");
        assertThrows(Scope.OutOfScope.class, () -> egov.narrow(List.of("x'); DROP TABLE events; --")));
    }

    @Test
    void noRoleAndNoInstancesSeesNothing() {
        Scope s = Scope.of(token(Map.of("preferred_username", "nobody")), "egov-viewer");
        assertFalse(s.any());
    }
}
