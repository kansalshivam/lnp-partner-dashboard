import { useState } from "react";
import { FlowGrid } from "../components/FlowGrid";
import { useTranslation } from "react-i18next";
import { Link } from "react-router-dom";
import type { Period } from "../api/client";
import { useFigure, useSettings } from "../api/hooks";
import { BarList, Card, Empty, PeriodSwitch, Ready, Stat } from "../components/ui";
import { WeeklyColumns } from "../components/WeeklyColumns";
import { StaffCard } from "./UsageStaff";
import { AccountFilter, forAccount, useAccountChoice } from "../components/AccountFilter";
import { weekly } from "../model/weeks";
import { people as peopleCount } from "../model/scope";
import { groupSum, num, objects, sum, time } from "../model/table";
import { ago, date, n, pct, words } from "../model/format";

export function Usage() {
  const { t } = useTranslation();
  return (
    <>
      <div className="page-head">
        <h1>{t("usage.title")}</h1>
        <p>{t("usage.lead")}</p>
      </div>
      <AccountFilter />
      <ApplicationsCard />
      <FlowGrid>
        <PeopleCard />
        <OutcomesCard />
        <QuietCard />
        <CertificatesCard />
        <LastActivityCard />
        <PaymentsCard />
        <StaffCard />
      </FlowGrid>
    </>
  );
}

function ApplicationsCard() {
  const { t } = useTranslation();
  const acct = useAccountChoice();
  const u01 = useFigure("U01");
  return (
    <Card question={t("usage.applicationsQ")} sub={acct ? t("accountFilter.perWeekOne", { account: acct }) : t("usage.perWeek")} figures={["U01"]}>
      <Ready queries={[u01]} lines={4}>
        {() => {
          const rows = forAccount(objects(u01.data), acct).map((r) => ({ day: String(r.day), applications: num(r.applications) ?? 0 }));
          const weeks = weekly(rows);
          if (weeks.length === 0) return <Empty />;
          return (
            <>
              <p className="answer">
                {n(sum(rows, "applications"))} <small>{t("account.applications").toLowerCase()}</small>
              </p>
              <WeeklyColumns weeks={weeks} label={t("usage.perWeek")} />
              <details>
                <summary className="card-sub" style={{ cursor: "pointer" }}>
                  {t("usage.col.applications")}
                </summary>
                <div className="table-wrap">
                  <table>
                    <tbody>
                      {weeks.map((w) => (
                        <tr key={w.week}>
                          <td>{date(new Date(`${w.week}T00:00:00Z`))}</td>
                          <td className="n">{n(w.applications)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </details>
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

function PeopleCard() {
  const { t } = useTranslation();
  const [period, setPeriod] = useState<Period>("30");
  const acct = useAccountChoice();
  const u13 = useFigure("U13", period);
  const u16 = useFigure("U16", period);
  const u17 = useFigure("U17", period);
  const u20 = useFigure("U20", period);
  const people = [
    { q: u13, col: "active_employees", label: t("usage.employees") },
    { q: u16, col: "active_admins", label: t("usage.admins") },
    { q: u17, col: "active_citizens", label: t("usage.citizens") },
  ];
  return (
    <Card
      question={t("usage.peopleQ")}
      sub={t(`period.in.${period}`)}
      figures={["U13", "U16", "U17", "U20"]}
      action={<PeriodSwitch value={period} onChange={setPeriod} />}
    >
      <Ready queries={[u13, u16, u17, u20]}>
        {() => {
          // One row per account: who used it in the period (anonymous people, counted).
          const accounts = new Map<string, number[]>();
          people.forEach((p, i) =>
            forAccount(objects(p.q.data), acct).forEach((r) => {
              const a = String(r.account_id);
              const row = accounts.get(a) ?? [0, 0, 0];
              row[i] = num(r[p.col]) ?? 0;
              accounts.set(a, row);
            }),
          );
          const rows = [...accounts.entries()].sort((a, b) => b[1].reduce((x, y) => x + y, 0) - a[1].reduce((x, y) => x + y, 0));
          return (
            <>
              <div className="stat-row">
                {people.map((p) => {
                  const r = forAccount(objects(p.q.data), acct);
                  return (
                    <Stat
                      key={p.col}
                      value={peopleCount(sum(r, p.col), n)}
                      label={
                        <>
                          {p.label}
                          <br />
                          {t("usage.inAccounts", { count: r.filter((x) => (num(x[p.col]) ?? 0) > 0).length })}
                        </>
                      }
                    />
                  );
                })}
                {!acct && <Stat
                  value={n(sum(objects(u20.data), "checks_started"))}
                  label={
                    <>
                      {t("usage.checks")}
                      <br />
                      {t("usage.checksSub")}
                    </>
                  }
                />}
              </div>
              {rows.length > 0 && (
                <details>
                  <summary className="card-sub" style={{ cursor: "pointer" }}>
                    {t("usage.whoTitle")}
                  </summary>
                  <div className="table-wrap">
                    <table>
                      <thead>
                        <tr>
                          <th scope="col">{t("usage.col.account")}</th>
                          <th scope="col" className="n">{t("usage.col.staff")}</th>
                          <th scope="col" className="n">{t("usage.col.admins")}</th>
                          <th scope="col" className="n">{t("usage.col.citizens")}</th>
                        </tr>
                      </thead>
                      <tbody>
                        {rows.map(([a, v]) => (
                          <tr key={a}>
                            <td>
                              <Link className="row-link" to={`/accounts/${encodeURIComponent(a)}`}>
                                {a}
                              </Link>
                            </td>
                            {v.map((x, i) => (
                              <td key={i} className="n">
                                {x ? n(x) : "—"}
                              </td>
                            ))}
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                  <p className="card-sub">{t("usage.notNamed")}</p>
                </details>
              )}
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

function OutcomesCard() {
  const { t } = useTranslation();
  const u02 = useFigure("U02");
  const acct = useAccountChoice();
  return (
    <Card question={t("usage.outcomesQ")} figures={["U02"]}>
      <Ready queries={[u02]}>
        {() => {
          if (acct) return <Empty>{t("accountFilter.notSplit")}</Empty>;
          const rows = objects(u02.data);
          if (rows.length === 0) return <Empty />;
          const total = sum(rows, "applications");
          return (
            <BarList
              label={t("usage.outcomesQ")}
              max={total}
              bars={rows
                .map((r) => ({
                  label: words(String(r.outcome)),
                  value: num(r.applications) ?? 0,
                  display: `${t("units.applications", { count: num(r.applications) ?? 0, formatted: n(num(r.applications)) })} · ${pct((num(r.applications) ?? 0) / total)}`,
                  tone: r.outcome === "rejected" || r.outcome === "revoked" ? ("danger" as const) : undefined,
                }))
                .sort((a, b) => b.value - a.value)}
            />
          );
        }}
      </Ready>
    </Card>
  );
}

function QuietCard() {
  const { t } = useTranslation();
  const settings = useSettings();
  const a13 = useFigure("A13");
  const acct = useAccountChoice();
  return (
    <Card question={t("usage.quietQ")} figures={["A13"]}>
      <Ready queries={[settings, a13]}>
        {() => {
          const rows = forAccount(objects(a13.data), acct);
          return (
            <>
              <p className="card-sub">{t("usage.quietSub", { days: settings.data!.dormantDays })}</p>
              {rows.length > 0 && (
                <p className="answer">
                  {n(rows.length)} <small>{t("usage.quietUnit", { count: rows.length })}</small>
                </p>
              )}
              {rows.length === 0 ? (
                <Empty>{t("usage.quietNone")}</Empty>
              ) : (
                <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th scope="col">{t("usage.col.account")}</th>
                      <th scope="col">{t("usage.col.lastApplication")}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {rows.map((r) => (
                      <tr key={String(r.account_id)}>
                        <td>
                          <Link className="row-link" to={`/accounts/${encodeURIComponent(String(r.account_id))}`}>
                            {String(r.account_id)}
                          </Link>
                        </td>
                        <td>{ago(time(r.last_application_at))}</td>
                      </tr>
                    ))}
                  </tbody>
                </table></div>
              )}
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

function CertificatesCard() {
  const { t } = useTranslation();
  const u03 = useFigure("U03");
  const acct = useAccountChoice();
  return (
    <Card question={t("usage.certificatesQ")} sub={t("usage.top10")} figures={["U03"]}>
      <Ready queries={[u03]}>
        {() => {
          const per = groupSum(forAccount(objects(u03.data), acct), "account_id", "certificates");
          if (per.size === 0) return <Empty />;
          const bars = [...per.entries()].sort((a, b) => b[1] - a[1]);
          return (
            <>
              <p className="answer">{n(bars.reduce((a, b) => a + b[1], 0))}</p>
              <BarList
                label={t("usage.certificatesQ")}
                unit="certificates"
                bars={bars.slice(0, 10).map(([acc, v]) => ({ label: acc, value: v, to: `/accounts/${encodeURIComponent(acc)}` }))}
              />
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

function PaymentsCard() {
  const { t } = useTranslation();
  const u05 = useFigure("U05");
  const acct = useAccountChoice();
  return (
    <Card question={t("usage.paymentsQ")} figures={["U05"]}>
      <Ready queries={[u05]}>
        {() => {
          const per = groupSum(forAccount(objects(u05.data), acct), "payment_mode", "payments");
          if (per.size === 0) return <Empty />;
          const total = [...per.values()].reduce((a, b) => a + b, 0);
          const modes = [...per.entries()].sort((a, b) => b[1] - a[1]);
          return (
            <>
              <p className="answer">
                {pct(modes[0][1] / total)} <small>{t("usage.paymentsLead", { mode: words(modes[0][0]).toLowerCase(), total: n(total) })}</small>
              </p>
              <BarList
                label={t("usage.paymentsQ")}
                max={total}
                bars={modes.map(([mode, v]) => ({ label: words(mode), value: v, display: `${t("units.payments", { count: v, formatted: n(v) })} · ${pct(v / total)}` }))}
              />
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

function LastActivityCard() {
  const { t } = useTranslation();
  const u18 = useFigure("U18");
  const acct = useAccountChoice();
  return (
    <Card question={t("usage.lastActivityQ")} sub={t("usage.longest12")} figures={["U18"]}>
      <Ready queries={[u18]}>
        {() => {
          const rows = forAccount(objects(u18.data), acct).sort((a, b) => (num(b.days_since_last_activity) ?? 0) - (num(a.days_since_last_activity) ?? 0));
          if (rows.length === 0) return <Empty />;
          return (
            <BarList
              label={t("usage.lastActivityQ")}
              bars={rows.slice(0, 12).map((r) => ({
                label: String(r.account_id),
                value: num(r.days_since_last_activity) ?? 0,
                display: t("units.days", { count: num(r.days_since_last_activity) ?? 0 }),
                to: `/accounts/${encodeURIComponent(String(r.account_id))}`,
              }))}
            />
          );
        }}
      </Ready>
    </Card>
  );
}
