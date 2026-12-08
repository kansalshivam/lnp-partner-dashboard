package org.egov.telemetry.dashboard;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * For browser sessions, the scope comes from the user's current Keycloak access token, not from what the login said
 * when the session began. Each request goes through the authorized-client manager, which renews the access token
 * when it is about to expire (Keycloak's lifespan, 5 minutes here). If Keycloak refuses to renew it (user disabled,
 * Keycloak session ended), the dashboard session ends too. So a revoked user, or a changed instance list, takes effect
 * within one token lifespan.
 */
public class CurrentLoginFilter extends OncePerRequestFilter {

    private static final Logger audit = LoggerFactory.getLogger("dashboard.audit");

    private final OAuth2AuthorizedClientManager clients;
    private final JwtDecoder jwt;

    public CurrentLoginFilter(OAuth2AuthorizedClientManager clients, JwtDecoder jwt) {
        this.clients = clients;
        this.jwt = jwt;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof OAuth2AuthenticationToken login)) {
            chain.doFilter(req, res);
            return;
        }
        try {
            OAuth2AuthorizedClient client = clients.authorize(OAuth2AuthorizeRequest
                    .withClientRegistrationId(login.getAuthorizedClientRegistrationId())
                    .principal(login).attribute(HttpServletRequest.class.getName(), req)
                    .attribute(HttpServletResponse.class.getName(), res).build());
            if (client == null) {
                throw new IllegalStateException("no authorized client");
            }
            // This request only: the scope is read from the current access token. The session keeps the login.
            SecurityContext ctx = SecurityContextHolder.createEmptyContext();
            // The (Jwt, authorities) constructor marks the token authenticated; the one-argument one does not.
            ctx.setAuthentication(new JwtAuthenticationToken(jwt.decode(client.getAccessToken().getTokenValue()),
                    login.getAuthorities()));
            SecurityContextHolder.setContext(ctx);
            try {
                chain.doFilter(req, res);
            } finally {
                SecurityContextHolder.clearContext();
            }
        } catch (RuntimeException e) {
            audit.warn("session ended: Keycloak no longer accepts the login of {} ({})", login.getName(),
                    e.getClass().getSimpleName());
            HttpSession s = req.getSession(false);
            if (s != null) {
                s.invalidate();
            }
            SecurityContextHolder.clearContext();
            if (req.getRequestURI().startsWith("/v1/")) {
                res.sendError(HttpServletResponse.SC_UNAUTHORIZED, "session ended");
            } else {
                res.sendRedirect("/");
            }
        }
    }
}
