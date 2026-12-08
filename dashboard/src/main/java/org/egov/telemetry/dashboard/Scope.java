package org.egov.telemetry.dashboard;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * What the caller may see. Taken only from the login (Keycloak claims), never from the request:
 * <ul>
 *   <li>{@code roles} containing the eGov role: every instance ({@link #all()});</li>
 *   <li>otherwise {@code instances}: the instance ids listed in the user's login. Each must look like an instance id
 *       (the contract's rule), so nothing but plain ids can ever reach a query.</li>
 * </ul>
 * A user with neither sees nothing: every figure request is refused.
 */
public record Scope(String user, boolean all, List<String> instances) {

    static final Pattern INSTANCE_ID = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}$");

    public static Scope of(Authentication auth, String egovRole) {
        Map<String, Object> claims = auth instanceof JwtAuthenticationToken j ? j.getToken().getClaims()
                : auth != null && auth.getPrincipal() instanceof OidcUser o ? o.getClaims() : Map.of();
        String user = String.valueOf(claims.getOrDefault("preferred_username", auth == null ? "anonymous" : auth.getName()));
        boolean egov = strings(claims.get("roles")).contains(egovRole);
        List<String> instances = new TreeSet<>(strings(claims.get("instances"))).stream()
                .filter(i -> INSTANCE_ID.matcher(i).matches()).toList();
        return new Scope(user, egov, egov ? List.of() : instances);
    }

    /** True when the caller may see something. */
    public boolean any() {
        return all || !instances.isEmpty();
    }

    /**
     * The instances a request may cover. {@code requested} narrows the scope (e.g. one instance); asking for an
     * instance outside the scope throws, so a partner cannot reach another partner's data by changing the request.
     */
    public List<String> narrow(Collection<String> requested) {
        if (requested == null || requested.isEmpty()) {
            return all ? List.of() : instances;
        }
        for (String r : requested) {
            if (!INSTANCE_ID.matcher(r).matches()) {
                throw new OutOfScope("not an instance id: " + r);
            }
            if (!all && !instances.contains(r)) {
                throw new OutOfScope(r + " is not in your scope");
            }
        }
        return new TreeSet<>(requested).stream().toList();
    }

    private static List<String> strings(Object v) {
        if (v instanceof Collection<?> c) {
            return c.stream().map(String::valueOf).toList();
        }
        return v == null ? List.of() : List.of(String.valueOf(v).split("\\s*,\\s*"));
    }

    /** A request for data outside the caller's scope (answered 403). */
    public static class OutOfScope extends RuntimeException {
        public OutOfScope(String message) {
            super(message);
        }
    }
}
