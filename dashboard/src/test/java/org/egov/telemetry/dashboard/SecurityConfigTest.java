package org.egov.telemetry.dashboard;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class SecurityConfigTest {

    @Test
    void apiRequestsAreRecognisedUnderTheContextPath() {
        MockHttpServletRequest api = new MockHttpServletRequest("GET", "/partner-dashboard/v1/figures/A06");
        api.setContextPath("/partner-dashboard");
        MockHttpServletRequest page = new MockHttpServletRequest("GET", "/partner-dashboard/accounts");
        page.setContextPath("/partner-dashboard");
        assertTrue(SecurityConfig.API.matches(api));
        assertFalse(SecurityConfig.API.matches(page));
    }

    @Test
    void policyAllowsOnlyItselfAndKeycloakForForms() {
        String csp = SecurityConfig.contentSecurityPolicy("https://sandbox.example.org/keycloak/realms/dash");
        assertTrue(csp.contains("script-src 'self';"));
        assertTrue(csp.contains("form-action 'self' https://sandbox.example.org"));
        assertTrue(csp.contains("frame-ancestors 'none'"));
        assertFalse(csp.contains("unsafe-eval"));
    }
}
