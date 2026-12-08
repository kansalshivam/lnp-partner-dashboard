package org.egov.telemetry.dashboard;

import java.net.URI;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Browser users log in through Keycloak (authorization code); scripts and other services call the API with a
 * Keycloak access token (Bearer). Only the health probes are open. Browser sessions follow the current Keycloak
 * token ({@link CurrentLoginFilter}), and signing out also ends the Keycloak session (OIDC RP-initiated logout);
 * otherwise the next request would sign the user straight back in without a password.
 */
@Configuration
public class SecurityConfig {

    @Bean
    OAuth2AuthorizedClientManager authorizedClients(ClientRegistrationRepository registrations,
                                                    OAuth2AuthorizedClientRepository authorized) {
        DefaultOAuth2AuthorizedClientManager m = new DefaultOAuth2AuthorizedClientManager(registrations, authorized);
        m.setAuthorizedClientProvider(OAuth2AuthorizedClientProviderBuilder.builder()
                .authorizationCode().refreshToken().build());
        return m;
    }

    /**
     * Bearer tokens: issuer checked, and expiry with 10 s of clock allowance instead of Spring's default 60 s, so a
     * disabled user's token stops working within its lifespan plus 10 s.
     */
    @Bean
    JwtDecoder jwtDecoder(DashboardSettings s) {
        NimbusJwtDecoder d = NimbusJwtDecoder.withIssuerLocation(s.issuerUri).build();
        d.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(Duration.ofSeconds(10)),
                new JwtIssuerValidator(s.issuerUri)));
        return d;
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, ClientRegistrationRepository clients,
                                 OAuth2AuthorizedClientManager authorized, JwtDecoder jwt, DashboardSettings s) throws Exception {
        OidcClientInitiatedLogoutSuccessHandler keycloakLogout = new OidcClientInitiatedLogoutSuccessHandler(clients);
        keycloakLogout.setPostLogoutRedirectUri("{baseUrl}/");
        http.authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**", "/actuator/health").permitAll()
                        .anyRequest().authenticated())
                .oauth2Login(Customizer.withDefaults())
                .oauth2ResourceServer(o -> o.jwt(Customizer.withDefaults()))
                .logout(l -> l.logoutSuccessHandler(keycloakLogout))
                // The pages call /v1/... in the background: when the session has ended they need a plain 401 (and then
                // send the person to sign in), not a redirect to Keycloak's page that a background request can't follow.
                .exceptionHandling(e -> e.defaultAuthenticationEntryPointFor(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED), API))
                .headers(h -> h
                        .contentSecurityPolicy(c -> c.policyDirectives(contentSecurityPolicy(s.issuerUri)))
                        .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.SAME_ORIGIN)))
                .addFilterAfter(new CurrentLoginFilter(authorized, jwt), BearerTokenAuthenticationFilter.class);
        return http.build();
    }

    /** Requests to the API (under the context path), answered 401 instead of a login redirect. */
    static final RequestMatcher API = request -> request.getRequestURI().startsWith(request.getContextPath() + "/v1/");

    /**
     * Everything from the service itself: scripts, styles, fonts, images and API calls. Inline style attributes are
     * allowed (the pages set bar widths that way); no inline scripts. Forms may go to Keycloak (signing out ends the
     * Keycloak session through a redirect). Never framed.
     */
    static String contentSecurityPolicy(String issuerUri) {
        URI issuer = URI.create(issuerUri);
        String keycloak = issuer.getScheme() + "://" + issuer.getAuthority();
        return "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; "
                + "font-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; object-src 'none'; "
                + "form-action 'self' " + keycloak;
    }
}
