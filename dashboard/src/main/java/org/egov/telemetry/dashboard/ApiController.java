package org.egov.telemetry.dashboard;

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The dashboard's API (described in api/openapi.yaml): who am I, which figures exist, and one figure within the caller's
 * scope. Every figure request is logged with the user and the instances it covered.
 */
@RestController
public class ApiController {

    private static final Logger audit = LoggerFactory.getLogger("dashboard.audit");

    private final DashboardSettings s;
    private final Figures figures;
    private final PostHogQueries posthog;

    public ApiController(DashboardSettings s, Figures figures, PostHogQueries posthog) {
        this.s = s;
        this.figures = figures;
        this.posthog = posthog;
    }

    @GetMapping("/v1/me")
    public Map<String, Object> me(Authentication auth, CsrfToken csrf) {
        Scope sc = Scope.of(auth, s.egovRole);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("user", sc.user());
        m.put("view", sc.all() ? "egov" : "partner");
        m.put("instances", sc.all() ? List.of("all") : sc.instances());
        if (csrf != null) {
            m.put("csrf", Map.of("header", csrf.getHeaderName(), "token", csrf.getToken())); // for signing out
        }
        return m;
    }

    /** eGov's settings the pages state in words ("stalled = no progress for N days"); the same for every view. */
    @GetMapping("/v1/settings")
    public Map<String, Object> settings(Authentication auth) {
        if (!Scope.of(auth, s.egovRole).any()) {
            throw new Scope.OutOfScope("no instances in your login");
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("stallDays", s.stallDays);
        m.put("dormantDays", s.dormantDays);
        m.put("targetBusinessDays", s.targetBusinessDays);
        m.put("freshnessTargetMinutes", s.freshnessTargetMinutes);
        m.put("headlineEnvironment", s.headlineEnvironment);
        m.put("periods", List.of("7", "30", "90", "all"));
        m.put("defaultPeriod", Figures.Period.D30.value);
        return m;
    }

    @GetMapping("/v1/figures")
    public List<Map<String, String>> list(Authentication auth) {
        if (!Scope.of(auth, s.egovRole).any()) {
            throw new Scope.OutOfScope("no instances in your login");
        }
        return figures.list().stream().map(f -> Map.of("id", f.id(), "title", f.title(), "kind", f.kind())).toList();
    }

    @GetMapping("/v1/figures/{id}")
    public Map<String, Object> figure(@PathVariable String id, @RequestParam(required = false) String instances,
                                      @RequestParam(required = false) String period, @RequestParam(required = false) String environment,
                                      Authentication auth) throws Exception {
        Scope sc = Scope.of(auth, s.egovRole);
        if (!sc.any()) {
            throw new Scope.OutOfScope("no instances in your login");
        }
        Figures.Figure f = figures.get(id);
        if (f == null) {
            throw new NotFound("no figure " + id);
        }
        List<String> covered = sc.narrow(instances == null ? null : Arrays.stream(instances.split(","))
                .map(String::trim).filter(x -> !x.isEmpty()).toList());
        Figures.Period p = Figures.Period.of(period);
        String env = chosenOrHeadline(environment);
        String key = figureKey(id, p, covered, env);
        PostHogQueries.Result r = posthog.run(key, Figures.sql(f, covered, s, p, env), f.live() ? s.liveRefreshMinutes : s.refreshMinutes);
        audit.info("figure={} user={} view={} instances={} cached={}", id, sc.user(), sc.all() ? "egov" : "partner",
                covered.isEmpty() ? "all" : covered, r.cached());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", f.id());
        m.put("title", f.title());
        m.put("instances", covered.isEmpty() ? List.of("all") : covered);
        m.put("period", p.value);
        m.put("asOf", Instant.ofEpochMilli(r.asOf()).toString());
        m.put("columns", r.columns());
        m.put("rows", r.rows());
        return m;
    }

    /** The accounts, services or service steps behind the figures, within the caller's scope; optionally one account. */
    @GetMapping("/v1/details/{id}")
    public Map<String, Object> detail(@PathVariable String id, @RequestParam(required = false) String instances,
                                      @RequestParam(required = false) String account, @RequestParam(required = false) String environment,
                                      Authentication auth) throws Exception {
        Scope sc = Scope.of(auth, s.egovRole);
        if (!sc.any()) {
            throw new Scope.OutOfScope("no instances in your login");
        }
        Figures.Figure d = figures.detail(id);
        if (d == null) {
            throw new NotFound("no detail list " + id);
        }
        List<String> covered = sc.narrow(instances == null ? null : Arrays.stream(instances.split(","))
                .map(String::trim).filter(x -> !x.isEmpty()).toList());
        String env = chosenOrHeadline(environment);
        Figures.detailSql(d, covered, s, account, env); // checks the account id and environment before anything runs
        // One PostHog query per list and scope, shared by every account page (PostHog's query limits); one account's
        // rows are picked here. Its account_id column holds the account.
        String key = detailKey(id, covered, env);
        PostHogQueries.Result r = posthog.run(key, Figures.detailSql(d, covered, s, null, env));
        List<Object> rows = r.rows();
        int col = r.columns().indexOf("account_id");
        if (account != null) {
            if (col < 0) {
                throw new IllegalStateException("detail list " + id + " has no account_id column");
            }
            rows = rows.stream().filter(row -> row instanceof List<?> l && account.equals(l.get(col))).toList();
        }
        audit.info("detail={} account={} user={} view={} instances={} cached={}", id, account, sc.user(),
                sc.all() ? "egov" : "partner", covered.isEmpty() ? "all" : covered, r.cached());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.id());
        m.put("title", d.title());
        m.put("instances", covered.isEmpty() ? List.of("all") : covered);
        m.put("asOf", Instant.ofEpochMilli(r.asOf()).toString());
        m.put("columns", r.columns());
        m.put("rows", rows);
        return m;
    }

    /** eGov only: PostHog's read budget as last reported, and the answers this service holds. */
    @GetMapping("/v1/status")
    public Map<String, Object> status(Authentication auth) {
        if (!Scope.of(auth, s.egovRole).all()) {
            throw new Scope.OutOfScope("the status is for eGov users");
        }
        return posthog.status();
    }

    /** The held answer's name: the same question from any user in the same scope shares one answer. */
    static String figureKey(String id, Figures.Period p, List<String> covered, String env) {
        return id + "|" + p.value + "|" + (covered.isEmpty() ? "ALL" : String.join(",", covered)) + "|" + (env == null ? "production" : env);
    }

    static String detailKey(String id, List<String> covered, String env) {
        return "detail:" + id + "||" + (covered.isEmpty() ? "ALL" : String.join(",", covered)) + "|" + (env == null ? "production" : env);
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    /** PostHog's limits reached and no earlier answer held: the card says to try again, with PostHog's wait. */
    @ExceptionHandler(PostHogQueries.Throttled.class)
    ResponseEntity<Map<String, Object>> throttled(PostHogQueries.Throttled e) {
        audit.warn("throttled: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header("Retry-After", Long.toString(e.retryAfterSeconds))
                .body(Map.of("error", "PostHog is limiting queries; try again later", "retryAfterSeconds",
                        e.retryAfterSeconds));
    }

    @ExceptionHandler(Scope.OutOfScope.class)
    ResponseEntity<Map<String, String>> outOfScope(Scope.OutOfScope e) {
        audit.warn("refused: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(NotFound.class)
    ResponseEntity<Map<String, String>> notFound(NotFound e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
    }

    static class NotFound extends RuntimeException {
        NotFound(String m) {
            super(m);
        }
    }

    private String chosenOrHeadline(String environment) {
        return environmentFor(environment, s);
    }

    /** The environment a page chose, else eGov's headline environment (null = production, the queries as written). */
    static String environmentFor(String chosen, DashboardSettings settings) {
        String env = blankToNull(chosen);
        if (env == null && !"production".equals(settings.headlineEnvironment)) {
            env = settings.headlineEnvironment;
        }
        return env;
    }
}
