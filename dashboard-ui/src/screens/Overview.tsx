import { useTranslation } from "react-i18next";
import { FlowGrid } from "../components/FlowGrid";
import { Link } from "react-router-dom";
import { useDetail, useFigure, useRegistry, useSettings } from "../api/hooks";
import { EnvironmentsCard } from "../components/Environments";
import { registryRows } from "../model/selection";
import { Attention } from "../components/Attention";
import { BarList, Card, Empty, Ready } from "../components/ui";
import { WeeklyColumns } from "../components/WeeklyColumns";
import { weekly } from "../model/weeks";
import { countBy, parseAccounts, type Status } from "../model/accounts";
import { summarise } from "../model/scope";
import { num, objects, sum, time } from "../model/table";
import { ago, n } from "../model/format";
import { round1 } from "../model/format";

/** eGov overview (R12.1a): who needs help, every partner instance side by side, then the platform in brief. */
export function Overview() {
  const { t } = useTranslation();
  return (
    <>
      <div className="page-head">
        <h1>{t("overview.title")}</h1>
        <p>{t("overview.lead")}</p>
      </div>
      <Attention />
      <PartnersCard />
      <EnvironmentsCard />
      <FlowGrid>
        <StatusCard />
        <UseCard />
      </FlowGrid>
    </>
  );
}

/** Every instance in one row each: the comparison eGov asked for ("aggregate" level, S3). */
function PartnersCard() {
  const { t } = useTranslation();
  const accounts = useDetail("accounts");
  const a08 = useFigure("A08");
  const o14 = useFigure("O14");
  const reg = useRegistry();
  const settings = useSettings();
  return (
    <Card question={t("overview.partnersQ")} sub={t("overview.partnersSub")} figures={["A10", "A06", "S01", "A13", "O14", "A08"]}>
      <Ready queries={[accounts, a08, o14, settings]} lines={3}>
        {() => {
          const list = parseAccounts(accounts.data);
          const state = new Map(objects(a08.data).map((r) => [String(r.instance_id), r]));
          const speed = new Map(objects(o14.data).map((r) => [String(r.scope), num(r.median_days)]));
          const partnerOf = new Map(registryRows(reg.data).map((r) => [r.instance, r.partner]));
          const instances = [...new Set(list.map((a) => a.instance))].sort(
            (a, b) => (partnerOf.get(a) ?? a).localeCompare(partnerOf.get(b) ?? b) || a.localeCompare(b),
          );
          const days = settings.data!;
          if (instances.length === 0) return <Empty>{t("accounts.noAccounts")}</Empty>;
          return (
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th scope="col">{t("overview.partnerCol")}</th>
                    <th scope="col">{t("overview.instanceCol")}</th>
                    <th scope="col" className="n">{t("instance.accounts")}</th>
                    <th scope="col" className="n">{t("instance.live")}</th>
                    <th scope="col" className="n">{t("status.stalled")}</th>
                    <th scope="col" className="n">{t("status.dormant")}</th>
                    <th scope="col" className="n">{t("overview.goLiveTypical")}</th>
                    <th scope="col">{t("overview.data")}</th>
                  </tr>
                </thead>
                <tbody>
                  {instances.map((i) => {
                    const s = summarise(i, list);
                    const st = state.get(i);
                    const silent = st && st.state === "silent";
                    const screensOnly = st && st.state === "screens only";
                    return (
                      <tr key={i}>
                        <td>{partnerOf.get(i) ?? "—"}</td>
                        <td>
                          <Link className="row-link" to={`/instances/${encodeURIComponent(i)}`}>{i}</Link>
                        </td>
                        <td className="n">{n(s.accounts)}</td>
                        <td className="n">{n(s.live)}</td>
                        <td className="n">{s.stalled ? <span className="chip chip-stalled">{n(s.stalled)}</span> : "0"}</td>
                        <td className="n">{n(s.dormant)}</td>
                        <td className="n">{speed.has(i) ? t("units.businessDays", { count: round1(speed.get(i)) }) : "—"}</td>
                        <td>
                          {st ? (
                            <span className={`chip ${silent ? "chip-dormant" : screensOnly ? "" : "chip-live"}`}>
                              {silent
                                ? time(st.last_heartbeat)
                                  ? t("overview.silentSince", { when: ago(time(st.last_heartbeat)) })
                                  : t("overview.silentNever")
                                : screensOnly
                                  ? t("dataHealth.screensOnly")
                                  : t("dataHealth.reporting")}
                            </span>
                          ) : (
                            "—"
                          )}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
              <details className="defs">
                <summary>{t("overview.defsTitle")}</summary>
                <ul>
                  <li>{t("overview.defLive", { days: days.dormantDays })}</li>
                  <li>{t("overview.defStuck", { days: days.stallDays })}</li>
                  <li>{t("overview.defQuiet", { days: days.dormantDays })}</li>
                  <li>{t("overview.defTypical")}</li>
                  <li>{t("overview.defData")}</li>
                </ul>
              </details>
            </div>
          );
        }}
      </Ready>
    </Card>
  );
}

const STATUS_ORDER: Status[] = ["live", "dormant", "settingUp", "stalled", "noRecord"];

function StatusCard() {
  const { t } = useTranslation();
  const accounts = useDetail("accounts");
  const settings = useSettings();
  return (
    <Card question={t("overview.q.live")} figures={["A06", "A07", "S01", "A13"]} to="/accounts">
      <Ready queries={[accounts, settings]}>
        {() => {
          const list = parseAccounts(accounts.data);
          if (list.length === 0) return <Empty>{t("accounts.noAccounts")}</Empty>;
          const counts = countBy(list, (a) => a.status);
          const live = list.filter((a) => a.status === "live").length;
          return (
            <>
              <p className="answer">
                {n(live)} <small>{t("overview.a.live", { total: n(list.length) })}</small>
              </p>
              <p className="card-sub">{t("overview.a.liveSub", { days: settings.data!.dormantDays })}</p>
              <BarList
                label={t("overview.q.live")}
                unit="accounts"
                max={list.length}
                bars={STATUS_ORDER.filter((s) => counts.get(s)).map((s) => ({
                  label: s === "live" ? t("status.liveInUse") : t(`status.${s}`),
                  value: counts.get(s) ?? 0,
                  tone: s === "stalled" ? ("danger" as const) : undefined,
                  to: `/accounts?status=${s}`,
                }))}
              />
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

function UseCard() {
  const { t } = useTranslation();
  const u01 = useFigure("U01");
  const u03 = useFigure("U03");
  return (
    <Card question={t("overview.q.use")} figures={["U01", "U03"]} to="/usage">
      <Ready queries={[u01, u03]}>
        {() => (
          <>
            <p className="answer">
              {n(sum(objects(u01.data), "applications"))} <small>{t("overview.a.useUnit")}</small>
            </p>
            <p className="card-sub">{t("overview.a.certs", { certs: n(sum(objects(u03.data), "certificates")) })}</p>
            <WeeklyColumns
              weeks={weekly(objects(u01.data).map((r) => ({ day: String(r.day), applications: num(r.applications) ?? 0 })))}
              label={t("usage.perWeek")}
              height={96}
            />
          </>
        )}
      </Ready>
    </Card>
  );
}
