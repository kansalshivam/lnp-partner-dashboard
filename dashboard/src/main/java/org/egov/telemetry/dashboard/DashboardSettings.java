package org.egov.telemetry.dashboard;

import jakarta.annotation.PostConstruct;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.egov.telemetry.common.SettingsCheck;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** All settings are environment variables; the service stops at start-up with every problem listed. */
@Component
public class DashboardSettings {

    @Value("${POSTHOG_HOST:https://us.posthog.com}") public String posthogHost;
    @Value("${POSTHOG_PROJECT_ID:}") public String posthogProjectId;
    @Value("${POSTHOG_PERSONAL_API_KEY:}") public String posthogKey;
    @Value("${DASHBOARD_EGOV_ROLE:egov-viewer}") public String egovRole;
    /**
     * How often a held answer is read again from PostHog. PostHog refreshes the stored copies the queries read every 15
     * minutes, so asking more often reads the same data again.
     */
    @Value("${DASHBOARD_REFRESH_MINUTES:15}") public int refreshMinutes;
    /** The same for the minute-level health figures (data received, freshness), which also read the newest events. */
    @Value("${DASHBOARD_LIVE_REFRESH_MINUTES:5}") public int liveRefreshMinutes;
    /** An answer nobody asked for in this many hours stops being refreshed (and is dropped after seven times that). */
    @Value("${DASHBOARD_KEEP_WARM_HOURS:24}") public int keepWarmHours;
    /** Below this much of PostHog's hourly read budget (MB) left, background refreshes wait and held answers are served. */
    @Value("${DASHBOARD_BUDGET_FLOOR_MB:2000}") public long budgetFloorMb;
    /** At start, ask the default pages (every figure, eGov and each instance, last 30 days) so the first visitor waits for nothing. */
    @Value("${DASHBOARD_WARM_AT_START:true}") public boolean warmAtStart;
    /** How long one PostHog query may run in the background before its card shows an error. */
    @Value("${DASHBOARD_QUERY_WAIT_SECONDS:120}") public int queryWaitSeconds;
    /** PostHog queries this service runs at once: PostHog Cloud allows 3 per project (posthog.com/docs/api/queries). */
    @Value("${DASHBOARD_POSTHOG_CONCURRENCY:3}") public int posthogConcurrency;
    /**
     * Requests the background refresh may send to PostHog's query API per hour (each query is one request, or more
     * while PostHog is still running it). PostHog allows 2400 per hour on the query API (posthog.com/docs/api/queries);
     * the default leaves a quarter of that for pages and anything else using the project.
     */
    @Value("${DASHBOARD_POSTHOG_REQUESTS_PER_HOUR:1800}") public int posthogRequestsPerHour;
    @Value("${KEYCLOAK_ISSUER_URI:}") public String issuerUri;
    @Value("${KEYCLOAK_CLIENT_ID:}") public String clientId;
    @Value("${KEYCLOAK_CLIENT_SECRET:}") public String clientSecret;
    // eGov's own choices: no defaults here, the service stops if any is missing.
    @Value("${DASHBOARD_STALL_DAYS:0}") public int stallDays;
    @Value("${DASHBOARD_DORMANT_DAYS:0}") public int dormantDays;
    @Value("${DASHBOARD_TARGET_BUSINESS_DAYS:0}") public int targetBusinessDays;
    @Value("${DASHBOARD_FRESHNESS_WINDOW_MINUTES:0}") public int freshnessWindowMinutes;
    @Value("${DASHBOARD_FRESHNESS_TARGET_MINUTES:0}") public int freshnessTargetMinutes;
    /** Accounts left out of every figure (e.g. the master catalogue account), comma-separated; may be empty. */
    @Value("${DASHBOARD_EXCLUDED_ACCOUNTS:}") public String excludedAccountsSetting;

    /**
     * The environment whose use (applications, office staff, citizens, payments) the figures count when no environment is
     * chosen on a page. Production for a production dashboard; "sandbox" for a sandbox.
     * Must be the environment of an instance in DASHBOARD_INSTANCES, or every use figure would stay at zero.
     */
    @Value("${DASHBOARD_HEADLINE_ENVIRONMENT:production}") public String headlineEnvironment;

    /** eGov's instance list: instance|partner|environment|host, separated by semicolons (e.g. sandbox|egov|sandbox|sandbox.example.org). */
    @Value("${DASHBOARD_INSTANCES:}") public String instancesSetting;

    static final Pattern ACCOUNT_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}");
    private static final Pattern INSTANCE_PART = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,127}");

    public record Instance(String id, String partner, String environment, String host) {}

    /** The instance list; a malformed entry throws, so nothing unchecked reaches a query. */
    public List<Instance> instances() {
        return Arrays.stream(instancesSetting.split(";")).map(String::trim).filter(x -> !x.isEmpty()).map(e -> {
            String[] p = e.split("[|]", -1);
            if (p.length != 4 || !Arrays.stream(p).allMatch(x -> INSTANCE_PART.matcher(x.trim()).matches())) {
                throw new IllegalArgumentException("DASHBOARD_INSTANCES must be instance|partner|environment|host separated by semicolons");
            }
            return new Instance(p[0].trim(), p[1].trim(), p[2].trim(), p[3].trim());
        }).toList();
    }

    private boolean instancesGood() {
        try {
            return !instances().isEmpty();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public List<String> excludedAccounts() {
        return Arrays.stream(excludedAccountsSetting.split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList();
    }

    @PostConstruct
    void validate() {
        new SettingsCheck("Dashboard")
                .required("POSTHOG_PROJECT_ID", posthogProjectId)
                .required("POSTHOG_PERSONAL_API_KEY", posthogKey)
                .required("KEYCLOAK_ISSUER_URI", issuerUri)
                .required("KEYCLOAK_CLIENT_ID", clientId)
                .required("KEYCLOAK_CLIENT_SECRET", clientSecret)
                .that(posthogHost.startsWith("https://") || posthogHost.startsWith("http://"),
                        "POSTHOG_HOST must start with http:// or https://")
                .that(refreshMinutes > 0, "DASHBOARD_REFRESH_MINUTES must be more than 0")
                .that(liveRefreshMinutes > 0, "DASHBOARD_LIVE_REFRESH_MINUTES must be more than 0")
                .that(keepWarmHours > 0, "DASHBOARD_KEEP_WARM_HOURS must be more than 0")
                .that(budgetFloorMb >= 0, "DASHBOARD_BUDGET_FLOOR_MB must be 0 or more")
                .that(queryWaitSeconds > 0, "DASHBOARD_QUERY_WAIT_SECONDS must be more than 0")
                .that(posthogConcurrency > 0, "DASHBOARD_POSTHOG_CONCURRENCY must be more than 0")
                .that(posthogRequestsPerHour > 0, "DASHBOARD_POSTHOG_REQUESTS_PER_HOUR must be more than 0")
                .that(stallDays > 0, "DASHBOARD_STALL_DAYS must be set (days without progress before an account counts as stalled)")
                .that(dormantDays > 0, "DASHBOARD_DORMANT_DAYS must be set (days without applications before a live account counts as dormant)")
                .that(targetBusinessDays > 0, "DASHBOARD_TARGET_BUSINESS_DAYS must be set (target business days to go live)")
                .that(freshnessWindowMinutes > 0, "DASHBOARD_FRESHNESS_WINDOW_MINUTES must be set")
                .that(freshnessTargetMinutes > 0, "DASHBOARD_FRESHNESS_TARGET_MINUTES must be set")
                .that(instancesGood(), "DASHBOARD_INSTANCES must be set: instance|partner|environment|host separated by semicolons")
                .that(instancesGood() && instances().stream().anyMatch(i -> i.environment().equals(headlineEnvironment)),
                        "DASHBOARD_HEADLINE_ENVIRONMENT (" + headlineEnvironment + ") must be the environment of an instance in"
                                + " DASHBOARD_INSTANCES, or the use figures stay at zero")
                .that(excludedAccounts().stream().allMatch(a -> ACCOUNT_ID.matcher(a).matches()),
                        "DASHBOARD_EXCLUDED_ACCOUNTS must be account ids separated by commas")
                .done();
    }
}
