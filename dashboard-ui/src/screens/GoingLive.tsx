import { useTranslation } from "react-i18next";
import { FlowGrid } from "../components/FlowGrid";
import { useDetail, useFigure, useSettings } from "../api/hooks";
import { AccountFilter, forAccount, useAccountChoice } from "../components/AccountFilter";
import { BarList, Card, Empty, Meter, Ready, Stat } from "../components/ui";
import { inferredSteps, parseAccounts, parseServiceSteps, stepNumber } from "../model/accounts";
import { EnvironmentsCard } from "../components/Environments";
import { median, num, objects, single, sum } from "../model/table";
import { n, pct, words } from "../model/format";
import { round1 } from "../model/format";

// Issues marked as needing eGov (S06) and eGov's follow-ups (S09) need lists eGov keeps by hand; nothing fills them yet,
// so their cards are left out until such a list exists. The figures stay in the query file.
export function GoingLive(_props: { egov: boolean }) {
  const { t } = useTranslation();
  return (
    <>
      <div className="page-head">
        <h1>{t("goingLive.title")}</h1>
        <p>{t("goingLive.lead")}</p>
      </div>
      <AccountFilter />
      <FlowGrid>
        <FunnelCard />
        <StuckCard />
        <TimeCard />
        <StageTimesCard />
        <AdminStepsCard />
        <ChecklistCard />
        <IssuesCard />
      </FlowGrid>
      <EnvironmentsCard />
    </>
  );
}

function FunnelCard() {
  const { t } = useTranslation();
  const acct = useAccountChoice();
  const o01 = useFigure("O01");
  const accounts = useDetail("accounts");
  if (acct) {
    return (
      <Card question={t("goingLive.funnelQ")} figures={["O01"]}>
        <Ready queries={[accounts]}>
          {() => {
            const a = parseAccounts(accounts.data).find((x) => x.id === acct);
            if (!a) return <Empty>{t("accountFilter.notFound", { account: acct })}</Empty>;
            return (
              <>
                <p className="answer">{t(`steps.${a.step}`)}</p>
                <p className="card-sub">{t("accountFilter.furthest", { account: acct })}</p>
              </>
            );
          }}
        </Ready>
      </Card>
    );
  }
  return (
    <Card question={t("goingLive.funnelQ")} sub={t("goingLive.funnelSub")} figures={["O01"]}>
      <Ready queries={[o01]}>
        {() => {
          const at = new Map(objects(o01.data).map((r) => [stepNumber(r.furthest_step), num(r.accounts) ?? 0]));
          const total = [...at.values()].reduce((a, b) => a + b, 0);
          if (total === 0) return <Empty />;
          return (
            <BarList
              label={t("goingLive.funnelQ")}
              unit="accounts"
              max={total}
              bars={[1, 2, 3, 4, 5, 6].map((s) => ({
                label: t(`steps.${s}`),
                value: at.get(s) ?? 0,
                to: undefined,
              }))}
            />
          );
        }}
      </Ready>
    </Card>
  );
}

/** Stalled accounts (S01–S03): how many, what share of those not live, and the longest. */
function StuckCard() {
  const { t } = useTranslation();
  const settings = useSettings();
  const acct = useAccountChoice();
  const s02 = useFigure("S02");
  const s03 = useFigure("S03");
  return (
    <Card question={t("overview.q.stuck")} figures={["S01", "S02", "S03"]} to="/accounts?status=stalled">
      <Ready queries={[settings, s02, s03]}>
        {() => {
          const rows = forAccount(objects(s03.data), acct).sort((a, b) => (num(b.days_since_step) ?? 0) - (num(a.days_since_step) ?? 0));
          if (rows.length === 0) return <Empty>{acct ? t("accountFilter.notStuck", { account: acct }) : t("overview.attentionNone")}</Empty>;
          const share = acct ? null : num(objects(s02.data)[0]?.share);
          return (
            <>
              <p className="answer">
                {n(rows.length)} <small>{t("overview.a.stuckUnit", { count: rows.length })}</small>
              </p>
              <p className="card-sub">
                {t("overview.a.stuckSub", { days: settings.data!.stallDays })}
                {share !== null && <> {t("overview.a.stuckShare", { share: pct(share) })}.</>}
              </p>
              <BarList
                label={t("overview.q.stuck")}
                bars={rows.slice(0, 8).map((r) => ({
                  label: String(r.account_id),
                  value: num(r.days_since_step) ?? 0,
                  display: t("units.days", { count: num(r.days_since_step) ?? 0 }),
                  tone: "danger" as const,
                  to: `/accounts/${encodeURIComponent(String(r.account_id))}`,
                }))}
              />
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

function TimeCard() {
  const { t } = useTranslation();
  const settings = useSettings();
  const acct = useAccountChoice();
  const o14 = useFigure("O14");
  const o15 = useFigure("O15");
  const o06 = useFigure("O06");
  return (
    <Card question={t("goingLive.timeQ")} figures={["O14", "O15", "O06"]}>
      <Ready queries={[settings, o14, o15, o06]}>
        {() => {
          if (acct) {
            const d = num(forAccount(objects(o06.data), acct)[0]?.business_days);
            if (d === null) return <Empty>{t("accountFilter.notLiveYet", { account: acct })}</Empty>;
            return (
              <div className="stat-row">
                <Stat value={t("units.businessDays", { count: round1(d) })} label={t("accountFilter.tookToGoLive", { account: acct })} />
                <Stat
                  value={d <= settings.data!.targetBusinessDays ? t("accountFilter.withinYes") : t("accountFilter.withinNo")}
                  label={t("goingLive.withinTarget", { target: settings.data!.targetBusinessDays })}
                />
              </div>
            );
          }
          const rows = objects(o14.data);
          const all = rows.find((r) => r.scope === "all instances") ?? rows[0];
          if (!all || !num(all.cases)) return <Empty />;
          const r15 = objects(o15.data)[0];
          const perInstance = rows.filter((r) => r.scope !== "all instances");
          return (
            <>
              <div className="stat-row">
                <Stat value={t("units.businessDays", { count: round1(num(all.median_days)) })} label={t("goingLive.median")} />
                <Stat value={t("units.businessDays", { count: round1(num(all.p90_days)) })} label={t("goingLive.p90")} />
                {r15 && num(r15.gone_live) ? (
                  <Stat value={pct(num(r15.share))} label={t("goingLive.withinTarget", { target: settings.data!.targetBusinessDays })} />
                ) : null}
              </div>
              <p className="card-sub">{t("goingLive.cases", { count: num(all.cases) ?? 0 })}</p>
              {perInstance.length > 1 && (
                <BarList
                  label={t("goingLive.median")}
                  bars={perInstance.map((r) => ({
                    label: String(r.scope),
                    value: num(r.median_days) ?? 0,
                    display: t("units.businessDays", { count: round1(num(r.median_days)) }),
                  }))}
                />
              )}
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

/** Typical business days of each stage, from the per-account (or per-service) figures. */
function StageTimesCard() {
  const { t } = useTranslation();
  const acct = useAccountChoice();
  const ids = ["O08", "O06", "O09", "O10", "O07", "O11"] as const;
  const q = { O08: useFigure("O08"), O06: useFigure("O06"), O09: useFigure("O09"), O10: useFigure("O10"), O07: useFigure("O07"), O11: useFigure("O11") };
  const labels: Record<(typeof ids)[number], string> = {
    O08: `${t("goingLive.toConfirmed")} · ${t("units.perAccount")}`,
    O06: `${t("goingLive.toLive")} · ${t("units.perAccount")}`,
    O09: `${t("goingLive.liveToFirstApp")} · ${t("units.perAccount")}`,
    O10: `${t("goingLive.toFirstCert")} · ${t("units.perAccount")}`,
    O07: `${t("goingLive.templateToLive")} · ${t("units.perService")}`,
    O11: `${t("goingLive.configTime")} · ${t("units.perService")}`,
  };
  return (
    <Card question={t("goingLive.stepsQ")} sub={t("goingLive.businessDays")} figures={[...ids]}>
      <Ready queries={Object.values(q)}>
        {() => {
          const bars = ids
            .map((id) => {
              const m = median(forAccount(objects(q[id].data), acct).map((r) => num(r.business_days)).filter((v): v is number => v !== null));
              return { label: labels[id], value: m ?? 0, display: m === null ? "—" : t("units.businessDays", { count: round1(m) }) };
            });
          return <BarList label={t("goingLive.stepsQ")} bars={bars} />;
        }}
      </Ready>
    </Card>
  );
}

function AdminStepsCard() {
  const { t } = useTranslation();
  const acct = useAccountChoice();
  const o13 = useFigure("O13");
  const steps = useDetail("service_steps", acct ?? undefined);
  return (
    <Card question={t("goingLive.adminQ")} sub={t("goingLive.adminSub")} figures={["O13"]}>
      <Ready queries={acct ? [o13, steps] : [o13]}>
        {() => {
          const rows = objects(o13.data);
          if (rows.length === 0) return <Empty />;
          if (acct) {
            // This account's services per step, a later step proving the earlier ones (as in the funnel itself).
            const order = rows.map((r) => String(r.step));
            const mine = parseServiceSteps(steps.data).filter((x) => x.account === acct);
            if (mine.length === 0) return <Empty>{t("accountFilter.noServices", { account: acct })}</Empty>;
            return (
              <BarList
                label={t("goingLive.adminQ")}
                unit="services"
                max={mine.length}
                bars={order
                  .filter((x) => x !== "Template viewed")
                  .map((x) => ({ label: words(x), value: mine.filter((st) => st.reached.has(x) || inferredSteps(order, st).has(x)).length }))}
              />
            );
          }
          return (
            <BarList
              label={t("goingLive.adminQ")}
              unit="services"
              bars={rows.filter((r) => r.step !== "Template viewed").map((r) => ({ label: words(String(r.step)), value: num(r.services) ?? 0 }))}
            />
          );
        }}
      </Ready>
    </Card>
  );
}

function ChecklistCard() {
  const { t } = useTranslation();
  const acct = useAccountChoice();
  const o12 = useFigure("O12");
  return (
    <Card question={t("goingLive.checklistQ")} sub={t("goingLive.checklistSub")} figures={["O12"]}>
      <Ready queries={[o12]}>
        {() => {
          const rows = forAccount(objects(o12.data), acct);
          const started = sum(rows, "started");
          const completed = sum(rows, "completed");
          if (started === 0) return <Empty />;
          return (
            <>
              <p className="answer">
                {pct(completed / started)} <small>{t("goingLive.checklistDone")}</small>
              </p>
              <Meter value={completed} max={started} label={t("goingLive.checklistCount", { completed: n(completed), started: n(started) })} />
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

function IssuesCard() {
  const { t } = useTranslation();
  const s04 = useFigure("S04");
  const s05 = useFigure("S05");
  const s07 = useFigure("S07");
  const acct = useAccountChoice();
  return (
    <Card question={t("goingLive.issuesQ")} sub={t("goingLive.issuesSub")} figures={["S04", "S05", "S07"]}>
      <Ready queries={[s04, s05, s07]}>
        {() => {
          if (acct) return <Empty>{t("accountFilter.notSplit")}</Empty>;
          const rows = objects(s04.data);
          if (rows.length === 0) return <Empty>{t("goingLive.issuesNone")}</Empty>;
          const r07 = objects(s07.data)[0];
          return (
            <>
              <p className="answer">
                {n(single(s05.data, "accounts_with_open_issue"))} <small>{t("goingLive.issuesUnit")}</small>
              </p>
              <BarList
                label={t("goingLive.issuesQ")}
                unit="issues"
                bars={rows.map((r) => ({
                  label: `${words(String(r.issue_type))} · ${t("goingLive.issueAccounts", { count: num(r.accounts) ?? 0 })}`,
                  value: num(r.open_issues) ?? 0,
                  tone: "danger" as const,
                }))}
              />
              {r07 && num(r07.cases) ? (
                <p className="card-sub">{t("goingLive.resolveTime", { days: n(num(r07.median_days), 1), count: num(r07.cases) ?? 0 })}</p>
              ) : null}
            </>
          );
        }}
      </Ready>
    </Card>
  );
}
