package org.egov.telemetry.dashboard;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * The questions the dashboard asks PostHog. Each figure is one file in resources/queries/figures, each list one file in
 * resources/queries/lists; both start from the shared steps in queries/base.sql. To add a figure, add a file.
 *
 * <p>A query reads the stored copies in PostHog (the posthog/ folder), not the raw events. When a person may see only some
 * instances, every read goes through the filter in {@link #onlyInstances}.
 */
@Component
public class Figures {

    /** {@code live}: needs data up to the minute, so it also reads the events newer than the stored copy. */
    public record Figure(String id, String title, String kind, boolean live, String sql) {
    }

    private static final EventCopy BACKEND_EVENTS = EventCopy.load("lnp_backend_events");
    private static final EventCopy SCREEN_EVENTS = EventCopy.load("lnp_screen_events");

    private final Map<String, Figure> figures = new LinkedHashMap<>();
    private final Map<String, Figure> lists = new LinkedHashMap<>();

    public Figures() {
        String base = QueryFiles.withParts(QueryFiles.read("queries/base.sql").sql());
        for (QueryFiles.SqlFile f : QueryFiles.folder("queries/figures")) {
            String id = f.name().substring(0, f.name().indexOf('-')); // A03-total-accounts.sql is figure A03
            add(figures, new Figure(id, f.header("title"), f.header("kind"), "true".equals(f.header("live")),
                    base + " " + QueryFiles.withParts(f.sql())));
        }
        for (QueryFiles.SqlFile f : QueryFiles.folder("queries/lists")) {
            add(lists, new Figure(f.name().replace(".sql", ""), f.header("title"), "detail", false,
                    base + " " + QueryFiles.withParts(f.sql())));
        }
    }

    private static void add(Map<String, Figure> to, Figure f) {
        if (f.title() == null || f.kind() == null) {
            throw new IllegalStateException("query file " + f.id() + " needs a '-- title:' and a '-- kind:' line");
        }
        if (to.put(f.id(), f) != null) {
            throw new IllegalStateException("two query files have the id " + f.id());
        }
    }

    public List<Figure> list() {
        return List.copyOf(figures.values());
    }

    public Figure get(String id) {
        return figures.get(id);
    }

    /** The lists behind the figures (accounts, services, service steps), for drilling down from a number. */
    public List<Figure> details() {
        return List.copyOf(lists.values());
    }

    public Figure detail(String id) {
        return lists.get(id);
    }

    /** The period a page asks for: the last 7, 30 or 90 days, or everything. */
    public enum Period {
        D7("7"), D30("30"), D90("90"), ALL("all");

        public final String value;

        Period(String value) {
            this.value = value;
        }

        public static Period of(String v) {
            if (v == null || v.isBlank()) {
                return D30;
            }
            for (Period p : values()) {
                if (p.value.equals(v)) {
                    return p;
                }
            }
            throw new IllegalArgumentException("period must be 7, 30, 90 or all");
        }

        String sql() {
            return this == ALL ? "toDateTime('1970-01-01 00:00:00')" : "now() - toIntervalDay(" + value + ")";
        }
    }

    public static String sql(Figure f, List<String> instances, DashboardSettings s, Period period) {
        return sql(f, instances, s, period, null);
    }

    /**
     * The query for these instances (an empty list means every instance) and this environment (null means production).
     * Only whole numbers, fixed text and values checked here or in {@link DashboardSettings} go into a query.
     */
    public static String sql(Figure f, List<String> instances, DashboardSettings s, Period period, String environment) {
        String env = environment == null ? "production" : environment;
        if (!env.equals("production") && s.instances().stream().noneMatch(i -> i.environment().equals(env))) {
            throw new IllegalArgumentException("no instance has the environment " + env);
        }
        boolean all = instances.isEmpty();
        String only = all ? "" : onlyInstances(instances);
        return f.sql()
                .replace("{instance_list}", instanceList(instances, only))
                .replace("{backend_events}", BACKEND_EVENTS.read(only, f.live()))
                .replace("{screen_events}", SCREEN_EVENTS.read(only, f.live()))
                .replace("{event_ids}", all ? "lnp_event_ids" : "scoped_events")
                .replace("{instances}", registryTable(s.instances()))
                .replace("{excluded_accounts}", excludedTable(s.excludedAccounts()))
                .replace("{use_environment}", env)
                .replace("{period_start}", period.sql())
                .replace("{stall_days}", Integer.toString(s.stallDays))
                .replace("{dormant_days}", Integer.toString(s.dormantDays))
                .replace("{target_business_days}", Integer.toString(s.targetBusinessDays))
                .replace("{freshness_window_minutes}", Integer.toString(s.freshnessWindowMinutes))
                .replace("{freshness_target_minutes}", Integer.toString(s.freshnessTargetMinutes));
    }

    /** A list's query: like {@link #sql}, narrowed to one account when {@code account} is given. */
    public static String detailSql(Figure d, List<String> instances, DashboardSettings s, String account) {
        return detailSql(d, instances, s, account, null);
    }

    public static String detailSql(Figure d, List<String> instances, DashboardSettings s, String account, String environment) {
        String filter = "1 = 1";
        if (account != null) {
            if (!DashboardSettings.ACCOUNT_ID.matcher(account).matches()) {
                throw new IllegalArgumentException("not an account id");
            }
            filter = "account_id = '" + account + "'";
        }
        return sql(d, instances, s, Period.D30, environment).replace("{account_filter}", filter);
    }

    /** Keeps the events of these instances: by the instance on the event, or by the website the event came from. */
    private static String onlyInstances(List<String> instances) {
        String in = inList(instances);
        return " WHERE instance_id IN " + in + " OR host IN (SELECT host FROM instance_registry_all WHERE instance_id IN " + in + ")";
    }

    private static String inList(List<String> instances) {
        for (String i : instances) {
            if (!Scope.INSTANCE_ID.matcher(i).matches()) {
                throw new IllegalArgumentException("not an instance id: " + i); // never reached: Scope checks first
            }
        }
        return instances.stream().map(i -> "'" + i + "'").collect(Collectors.joining(", ", "(", ")"));
    }

    private static String instanceList(List<String> instances, String only) {
        if (instances.isEmpty()) {
            return "instance_registry AS ({instances})";
        }
        return "instance_registry_all AS ({instances}), "
                + "instance_registry AS (SELECT * FROM instance_registry_all WHERE instance_id IN " + inList(instances) + "), "
                + "scoped_events AS (SELECT * FROM lnp_event_ids" + only + ")";
    }

    /** DASHBOARD_INSTANCES as a table: it maps a website to its instance, so screen events reach the right partner. */
    static String registryTable(List<DashboardSettings.Instance> instances) {
        return instances.stream().map(i -> "SELECT '" + i.id() + "' AS instance_id, '" + i.partner() + "' AS partner_id, '"
                + i.environment() + "' AS environment, '" + i.host() + "' AS host").collect(Collectors.joining(" UNION ALL "));
    }

    static String excludedTable(List<String> accounts) {
        if (accounts.isEmpty()) {
            return "SELECT '' AS account_id, '' AS reason WHERE 1 = 0";
        }
        for (String a : accounts) {
            if (!DashboardSettings.ACCOUNT_ID.matcher(a).matches()) {
                throw new IllegalArgumentException("not an account id: " + a); // never reached: settings are checked
            }
        }
        return accounts.stream().map(a -> "SELECT '" + a + "' AS account_id, 'set by eGov' AS reason")
                .collect(Collectors.joining(" UNION ALL "));
    }

    /** A stored copy in PostHog: its name, its columns and the query PostHog fills it with (posthog/name.sql). */
    private record EventCopy(String name, String columns, String query) {

        static EventCopy load(String name) {
            QueryFiles.SqlFile f = QueryFiles.read("posthog/" + name + ".sql");
            // The marked place in the file takes the condition that keeps only events newer than the stored copy.
            String newer = "AND timestamp > now() - toIntervalDay(1) AND created_at > (SELECT max(created_at) FROM " + name + ")";
            String query = new QueryFiles.SqlFile(name, f.text().replace("-- {only_newer}", newer)).sql();
            return new EventCopy(name, f.header("columns"), query);
        }

        /** What a query reads: the copy, narrowed to some instances, and for a live figure the newer events too. */
        String read(String only, boolean live) {
            if (only.isEmpty() && !live) {
                return name;
            }
            String stored = "SELECT " + columns + " FROM " + name + only;
            return "(" + stored + (live ? " UNION ALL SELECT " + columns + " FROM (" + query + ")" + only : "") + ")";
        }
    }
}
