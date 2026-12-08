package org.egov.telemetry.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class FiguresTest {

    private final Figures figures;

    FiguresTest() {
        figures = new Figures();
    }

    /** Test inputs only; eGov sets the real values. */
    static DashboardSettings settings(String excluded) {
        DashboardSettings s = new DashboardSettings();
        s.stallDays = 11;
        s.dormantDays = 31;
        s.targetBusinessDays = 6;
        s.freshnessWindowMinutes = 16;
        s.freshnessTargetMinutes = 61;
        s.excludedAccountsSetting = excluded;
        s.instancesSetting = "uat-1|egov|uat|uat.example.org;north|acme|production|licences.north.example";
        s.refreshMinutes = 15;
        s.liveRefreshMinutes = 5;
        s.keepWarmHours = 24;
        s.budgetFloorMb = 2000;
        s.posthogRequestsPerHour = 1800;
        return s;
    }

    private static final DashboardSettings S = settings("BASETENANT");

    /** A {name} nobody filled in. */
    private static final Pattern LEFT_OVER = Pattern.compile("\\{[a-z_]+[:}]");

    @Test
    void theFiguresLoad() {
        assertFalse(figures.list().isEmpty());
    }

    @Test
    void choosingAnEnvironmentChangesOnlyTheHeadlineFilter() {
        Figures.Figure u13 = figures.get("U13");
        String prod = Figures.sql(u13, List.of("uat-1"), S, Figures.Period.D30);
        String uat = Figures.sql(u13, List.of("uat-1"), S, Figures.Period.D30, "uat");
        assertTrue(prod.contains("(environment = 'production' OR (app = 'admin'"));
        assertTrue(uat.contains("(environment = 'uat' OR (app = 'admin'"));
        assertTrue(uat.contains("WHERE environment = 'uat' AND event != 'telemetry_heartbeat'"));
        assertEquals(prod, Figures.sql(u13, List.of("uat-1"), S, Figures.Period.D30, "production"));
        // E02 compares environments; it keeps its own production test whichever environment is chosen.
        assertTrue(Figures.sql(figures.get("E02"), List.of(), S, Figures.Period.D30, "uat").contains("minIf(ts, environment = 'production')"));
        assertTrue(Figures.sql(figures.get("U12"), List.of(), S, Figures.Period.D30, "uat").contains("app = 'validator' AND environment = 'uat'"));
    }

    @Test
    void anEnvironmentNotInTheInstanceListIsRefused() {
        Figures.Figure f = figures.get("U13");
        assertThrows(IllegalArgumentException.class, () -> Figures.sql(f, List.of(), S, Figures.Period.D30, "sandbox"));
        assertThrows(IllegalArgumentException.class, () -> Figures.sql(f, List.of(), S, Figures.Period.D30, "uat' OR 1=1 --"));
    }

    @Test
    void scopedQueriesReadEventsOnlyThroughTheScopeFilter() {
        String filter = " WHERE instance_id IN ('partner-north') OR host IN (SELECT host FROM instance_registry_all WHERE instance_id IN ('partner-north'))";
        for (Figures.Figure f : figures.list()) {
            String sql = Figures.sql(f, List.of("partner-north"), S, Figures.Period.D30);
            // The only raw reads left are the live tails (events newer than the stored copy) of the minute-level figures.
            // Each tail is a subquery that the scope filter follows directly: "... UNION ALL SELECT ... FROM (<tail>) WHERE <filter>".
            java.util.regex.Matcher m = Pattern.compile("\\bFROM events\\b").matcher(sql);
            int raw = 0;
            while (m.find()) {
                raw++;
                boolean filtered = false;
                int pos = m.start();
                for (int level = 0; level < 3 && !filtered; level++) {
                    int open = enclosingParen(sql, pos);
                    assertTrue(open >= 0, f.id() + " raw read outside any subquery");
                    filtered = sql.startsWith(filter, closingParen(sql, open) + 1);
                    pos = open;
                }
                assertTrue(filtered, f.id() + " live tail is not under the scope filter");
            }
            assertEquals(f.live() ? 2 : 0, raw, f.id() + " raw reads");
            assertFalse(LEFT_OVER.matcher(sql).find(), f.id());
            assertTrue(sql.contains("IN ('partner-north')"), f.id());
        }
    }

    @Test
    void everyPlaceholderIsFilledInBothForms() {
        for (Figures.Figure f : figures.list()) {
            for (List<String> scope : List.of(List.<String>of(), List.of("partner-north"))) {
                for (Figures.Period p : Figures.Period.values()) {
                    String sql = Figures.sql(f, scope, S, p);
                    assertFalse(LEFT_OVER.matcher(sql).find(), f.id() + " " + p + " left a placeholder");
                    assertFalse(sql.contains("--"), f.id() + " left a comment");
                }
            }
        }
    }

    @Test
    void eGovSettingsReachTheQueries() {
        assertTrue(Figures.sql(figures.get("S03"), List.of(), S, Figures.Period.D30).contains("toIntervalDay(11)"));
        assertTrue(Figures.sql(figures.get("A13"), List.of(), S, Figures.Period.D30).contains("toIntervalDay(31)"));
        assertTrue(Figures.sql(figures.get("A11"), List.of(), S, Figures.Period.D30)
                .contains("SELECT 'BASETENANT' AS account_id"));
        assertTrue(Figures.sql(figures.get("A11"), List.of(), settings(""), Figures.Period.D30)
                .contains("SELECT '' AS account_id, '' AS reason WHERE 1 = 0"));
    }

    @Test
    void periodChoosesTheStartOfTheWindow() {
        String any = figures.list().stream().filter(f -> f.sql().contains("{period_start}")).findFirst().orElseThrow().id();
        assertTrue(Figures.sql(figures.get(any), List.of(), S, Figures.Period.D7).contains("now() - toIntervalDay(7)"));
        assertTrue(Figures.sql(figures.get(any), List.of(), S, Figures.Period.ALL).contains("toDateTime('1970-01-01 00:00:00')"));
        assertEquals(Figures.Period.D30, Figures.Period.of(null));
        assertEquals(Figures.Period.D90, Figures.Period.of("90"));
        assertThrows(IllegalArgumentException.class, () -> Figures.Period.of("365"));
        assertThrows(IllegalArgumentException.class, () -> Figures.Period.of("30) OR 1=1"));
    }

    @Test
    void eGovGetsTheUnscopedQuery() {
        Figures.Figure f = figures.get("T04");
        assertEquals(Figures.sql(f, List.of(), S, Figures.Period.D30),
                Figures.sql(f, List.of(), S, Figures.Period.D30));
        assertFalse(Figures.sql(f, List.of(), S, Figures.Period.D30).contains("scoped_events"));
    }

    @Test
    void substitutionRefusesAnythingButInstanceIds() {
        Figures.Figure f = figures.get("T04");
        assertThrows(IllegalArgumentException.class,
                () -> Figures.sql(f, List.of("a') OR 1=1 --"), S, Figures.Period.D30));
    }

    @Test
    void detailListsAreScopedAndFilledLikeTheFigures() {
        Pattern rawRead = Pattern.compile("\\bFROM events\\b(?! WHERE properties\\.instance_id IN)");
        assertEquals(Set.of("accounts", "services", "service_steps"),
                figures.details().stream().map(Figures.Figure::id).collect(Collectors.toSet()));
        for (Figures.Figure d : figures.details()) {
            String scoped = Figures.detailSql(d, List.of("partner-north"), S, null);
            assertFalse(rawRead.matcher(scoped).find(), d.id());
            assertTrue(scoped.contains("IN ('partner-north')"), d.id());
            assertTrue(scoped.contains("WHERE 1 = 1") || scoped.contains("AND 1 = 1"), d.id());
            String one = Figures.detailSql(d, List.of(), S, "ACC17");
            assertTrue(one.contains("account_id = 'ACC17'"), d.id());
            assertFalse(LEFT_OVER.matcher(one).find(), d.id());
        }
        assertTrue(Figures.detailSql(figures.detail("accounts"), List.of(), S, null).contains("toIntervalDay(11)"));
    }

    @Test
    void detailAccountMustBeAnAccountId() {
        assertThrows(IllegalArgumentException.class,
                () -> Figures.detailSql(figures.detail("accounts"), List.of(), S, "x' OR '1'='1"));
    }

    @Test
    void theInstanceListComesFromTheSetting() {
        String sql = Figures.sql(new Figures().get("A08"), List.of(), S, Figures.Period.of("30"));
        assertTrue(sql.contains("SELECT 'uat-1' AS instance_id, 'egov' AS partner_id, 'uat' AS environment, 'uat.example.org' AS host"), sql);
    }

    @Test
    void aMalformedInstanceListIsRefusedNotQueried() {
        DashboardSettings s = settings("");
        s.instancesSetting = "uat-1|egov|uat|x' OR '1'='1";
        assertThrows(IllegalArgumentException.class, s::instances);
        s.instancesSetting = "only-three|parts|here";
        assertThrows(IllegalArgumentException.class, s::instances);
    }

    @Test
    void theHeadlineEnvironmentIsUsedWhenNoneIsChosen() {
        DashboardSettings s = settings("");
        s.headlineEnvironment = "production";
        assertEquals(null, ApiController.environmentFor(null, s));
        assertEquals("sandbox", ApiController.environmentFor("sandbox", s));
        s.headlineEnvironment = "uat";
        assertEquals("uat", ApiController.environmentFor(null, s));
        assertEquals("uat", ApiController.environmentFor(" ", s));
        assertEquals("production", ApiController.environmentFor("production", s));
        Figures.Figure f = figures.get("A06");
        String q = Figures.sql(f, List.of(), s, Figures.Period.D30, ApiController.environmentFor(null, s));
        assertTrue(q.contains("environment = 'uat' AND event != 'telemetry_heartbeat'"), "use counted in uat");
    }

    @Test
    void aHeadlineEnvironmentOutsideTheInstanceListStopsTheStart() {
        DashboardSettings s = settings("");
        s.posthogHost = "https://us.posthog.com";
        s.queryWaitSeconds = 120;
        s.posthogConcurrency = 3;
        s.posthogRequestsPerHour = 1800;
        s.posthogProjectId = "1";
        s.posthogKey = "phx_test";
        s.issuerUri = "http://kc";
        s.clientId = "c";
        s.clientSecret = "x";
        s.headlineEnvironment = "uat";
        s.validate();                       // uat is in the list: fine
        s.headlineEnvironment = "sandbox";  // not in the list
        assertThrows(RuntimeException.class, s::validate);
        s.instancesSetting = "uat-1|egov|uat|uat.example.org";
        s.headlineEnvironment = "production"; // no production instance: every use figure would be zero
        assertThrows(RuntimeException.class, s::validate);
    }

    @Test
    void excludedAccountsMustBeAccountIds() {
        assertThrows(IllegalArgumentException.class, () -> Figures.excludedTable(List.of("x' OR '1'='1")));
        assertEquals(List.of("A", "B"), settings(" A , ,B ").excludedAccounts());
    }

    private static int enclosingParen(String s, int from) {
        int depth = 0;
        for (int i = from - 1; i >= 0; i--) {
            if (s.charAt(i) == ')') {
                depth++;
            } else if (s.charAt(i) == '(' && depth-- == 0) {
                return i;
            }
        }
        return -1;
    }

    private static int closingParen(String s, int open) {
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            if (s.charAt(i) == '(') {
                depth++;
            } else if (s.charAt(i) == ')' && --depth == 0) {
                return i;
            }
        }
        return -1;
    }
}
