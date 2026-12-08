import { useState } from "react";
import { FlowGrid } from "../components/FlowGrid";
import { useTranslation } from "react-i18next";
import { Link } from "react-router-dom";
import type { Period } from "../api/client";
import { useFigure, useSettings } from "../api/hooks";
import { BarList, Card, Empty, PeriodSwitch, Ready, Stat } from "../components/ui";
import { groupSum, median, num, objects, single, time } from "../model/table";
import { ago, minutesAsWords, n, pct, words } from "../model/format";
import { round1 } from "../model/format";

export function DataHealth() {
  const { t } = useTranslation();
  return (
    <>
      <div className="page-head">
        <h1>{t("dataHealth.title")}</h1>
        <p>{t("dataHealth.lead")}</p>
      </div>
      <InstancesCard />
      <FreshnessCard />
      <FlowGrid>
        <AccountsCard />
        <QualityCard />
        <SilentAccountsCard />
        <ExcludedCard />
      </FlowGrid>
    </>
  );
}

function InstancesCard() {
  const { t } = useTranslation();
  const a08 = useFigure("A08");
  const a09 = useFigure("A09");
  return (
    <Card question={t("dataHealth.instancesQ")} figures={["A08", "A09"]}>
      <Ready queries={[a08, a09]}>
        {() => {
          const rows = objects(a08.data);
          if (rows.length === 0) return <Empty />;
          const stage = new Map(objects(a09.data).map((r) => [String(r.instance_id), String(r.stage)]));
          return (
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th scope="col">{t("dataHealth.col.instance")}</th>
                    <th scope="col">{t("dataHealth.col.environment")}</th>
                    <th scope="col">{t("dataHealth.col.stage")}</th>
                    <th scope="col">{t("dataHealth.col.state")}</th>
                  </tr>
                </thead>
                <tbody>
                  {rows.map((r) => {
                    const ok = r.state === "reporting";
                    const screensOnly = r.state === "screens only";
                    return (
                      <tr key={String(r.instance_id)}>
                        <td>{String(r.instance_id)}</td>
                        <td>{words(String(r.environment))}</td>
                        <td>{stage.has(String(r.instance_id)) ? words(stage.get(String(r.instance_id))) : "—"}</td>
                        <td>
                          <span className={`chip ${ok ? "chip-live" : screensOnly ? "chip" : "chip-stalled"}`}>
                            <span className="chip-dot" aria-hidden />
                            {ok ? t("dataHealth.reporting") : screensOnly ? t("dataHealth.screensOnly") : t("dataHealth.silent")}
                          </span>{" "}
                          <span className="muted">
                            {screensOnly
                              ? t("dataHealth.screensOnlyNote")
                              : time(r.last_heartbeat)
                                ? t("dataHealth.lastSignal", { when: ago(time(r.last_heartbeat)) })
                                : t("overview.silentNever")}
                          </span>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          );
        }}
      </Ready>
    </Card>
  );
}

function FreshnessCard() {
  const { t } = useTranslation();
  const settings = useSettings();
  const h06 = useFigure("H06");
  const t01 = useFigure("T01");
  return (
    <Card question={t("dataHealth.freshnessQ")} figures={["H06", "T01"]}>
      <Ready queries={[settings, h06, t01]} lines={5}>
        {() => {
          const rows = objects(h06.data);
          if (rows.length === 0) return <Empty />;
          const fresh = new Map(objects(t01.data).map((r) => [`${r.instance_id}|${r.data_type}`, String(r.freshness)]));
          return (
            <>
              <p className="card-sub">{t("dataHealth.freshnessSub", { target: minutesAsWords(settings.data!.freshnessTargetMinutes) })}</p>
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th scope="col">{t("dataHealth.col.instance")}</th>
                      <th scope="col">{t("dataHealth.col.data")}</th>
                      <th scope="col">{t("dataHealth.col.lastReceived")}</th>
                      <th scope="col">{t("dataHealth.col.state")}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {rows.map((r, i) => {
                      // One rule for every kind of data: on time when within eGov's freshness target (T01 for product
                      // events; the same target applied to screen events, which T01 does not cover).
                      const f = fresh.get(`${r.instance_id}|${r.data_type}`) ??
                        ((num(r.minutes_ago) ?? Infinity) <= settings.data!.freshnessTargetMinutes ? "within target" : "late");
                      const first = i === 0 || rows[i - 1].instance_id !== r.instance_id;
                      return (
                        <tr key={`${r.instance_id}|${r.data_type}`}>
                          <td>{first ? <strong>{String(r.instance_id)}</strong> : null}</td>
                          <td>{words(String(r.data_type))}</td>
                          <td>{ago(time(r.last_received))}</td>
                          <td>
                            <span className={`chip ${f === "within target" ? "chip-live" : "chip-dormant"}`}>
                              {f === "within target" ? t("dataHealth.withinTarget") : t("dataHealth.late")}
                            </span>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

function AccountsCard() {
  const { t } = useTranslation();
  const a03 = useFigure("A03");
  const e01 = useFigure("E01");
  const a10 = useFigure("A10");
  const e02 = useFigure("E02");
  return (
    <Card question={t("dataHealth.accountsQ")} figures={["E01", "A03", "A10", "E02"]}>
      <Ready queries={[a03, e01, a10, e02]}>
        {() => {
          const country = groupSum(objects(a03.data).filter((r) => r.environment === "production"), "country", "accounts");
          const sandboxDays = median(objects(e02.data).map((r) => num(r.days)).filter((v): v is number => v !== null));
          return (
            <>
              <h3>{t("dataHealth.byEnvironment")}</h3>
              <BarList label={t("dataHealth.byEnvironment")} unit="accounts" bars={objects(e01.data).map((r) => ({ label: words(String(r.environment)), value: num(r.accounts) ?? 0 }))} />
              {/* Real account messages carry no country (sign-off, known limits): shown only when some account has one. */}
              {[...country.keys()].some((c) => c && c !== "null") && (
                <>
                  <h3>{t("dataHealth.byCountry")}</h3>
                  <BarList
                    label={t("dataHealth.byCountry")}
                    unit="accounts"
                    bars={[...country.entries()]
                      .sort((a, b) => b[1] - a[1])
                      .map(([c, v]) => ({ label: c && c !== "null" ? c : t("dataHealth.unknownCountry"), value: v }))}
                  />
                </>
              )}
              <h3>{t("dataHealth.perInstance")}</h3>
              <BarList label={t("dataHealth.perInstance")} unit="accounts" bars={objects(a10.data).map((r) => ({ label: String(r.instance_id), value: num(r.accounts) ?? 0 }))} />
              {sandboxDays !== null && (
                <div className="stat-row">
                  <Stat value={t("units.days", { count: round1(sandboxDays) })} label={t("dataHealth.sandboxToProd")} />
                </div>
              )}
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

function QualityCard() {
  const { t } = useTranslation();
  const t03 = useFigure("T03");
  const t04 = useFigure("T04");
  const a12 = useFigure("A12");
  return (
    <Card question={t("dataHealth.qualityQ")} figures={["T03", "T04", "A12"]}>
      <Ready queries={[t03, t04, a12]}>
        {() => {
          const rows = objects(t03.data);
          const without = rows.reduce((a, r) => a + (num(r.without_account) ?? 0), 0);
          const events = rows.reduce((a, r) => a + (num(r.events) ?? 0), 0);
          return (
            <div className="stat-row">
              <Stat value={events ? pct(without / events) : "—"} label={`${t("dataHealth.withoutAccount")} (${n(without)})`} />
              <Stat value={pct(single(t04.data, "duplicate_share"))} label={`${t("dataHealth.duplicates")} (${n(single(t04.data, "duplicates_removed"))})`} />
              <Stat value={n(objects(a12.data).length)} label={t("dataHealth.noHistory")} />
            </div>
          );
        }}
      </Ready>
    </Card>
  );
}

function SilentAccountsCard() {
  const { t } = useTranslation();
  const [period, setPeriod] = useState<Period>("30");
  const t02 = useFigure("T02", period);
  return (
    <Card
      question={t("dataHealth.silentAccounts", { period: t(`period.in.${period}`) })}
      figures={["T02"]}
      action={<PeriodSwitch value={period} onChange={setPeriod} />}
    >
      <Ready queries={[t02]}>
        {() => {
          const rows = objects(t02.data);
          if (rows.length === 0) return <Empty>{t("states.none")}</Empty>;
          return (
            <>
              <p className="answer">{n(rows.length)}</p>
              <div className="subjects">
                {rows.map((r) => (
                  <Link key={String(r.account_id)} className="chip" to={`/accounts/${encodeURIComponent(String(r.account_id))}`}>
                    {String(r.account_id)}
                  </Link>
                ))}
              </div>
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

function ExcludedCard() {
  const { t } = useTranslation();
  const a11 = useFigure("A11");
  return (
    <Card question={t("dataHealth.excluded")} figures={["A11"]}>
      <Ready queries={[a11]}>
        {() => {
          const rows = objects(a11.data);
          if (rows.length === 0) return <Empty>{t("dataHealth.excludedNone")}</Empty>;
          return (
            <div className="subjects">
              {rows.map((r) => (
                <span key={String(r.account_id)} className="chip">
                  {String(r.account_id)}
                </span>
              ))}
            </div>
          );
        }}
      </Ready>
    </Card>
  );
}
