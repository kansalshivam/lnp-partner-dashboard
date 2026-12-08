import { useTranslation } from "react-i18next";
import { FlowGrid } from "../components/FlowGrid";
import { Link } from "react-router-dom";
import { useFigure } from "../api/hooks";
import { BarList, Card, Empty, Ready, Stat } from "../components/ui";
import { num, objects, single, sum } from "../model/table";
import { n, pct, words } from "../model/format";

export function Services() {
  const { t } = useTranslation();
  return (
    <>
      <div className="page-head">
        <h1>{t("services.title")}</h1>
        <p>{t("services.lead")}</p>
      </div>
      <FlowGrid>
        <TemplatesCard />
        <CountCard />
        <OriginCard />
        <ChangesCard />
        <FeaturesCard />
        <PublishedCard />
        <ReuseCard />
      </FlowGrid>
    </>
  );
}

function TemplatesCard() {
  const { t } = useTranslation();
  const v03 = useFigure("V03");
  return (
    <Card question={t("services.templatesQ")} sub={t("services.templatesSub")} figures={["V03"]}>
      <Ready queries={[v03]}>
        {() => {
          const rows = objects(v03.data);
          if (rows.length === 0) return <Empty />;
          // A service built without a template carries its own code (OWN_…) as its "template": one row for all of them.
          const own = rows.filter((r) => String(r.template_type).startsWith("OWN_"));
          const bars = rows
            .filter((r) => !String(r.template_type).startsWith("OWN_"))
            .map((r) => ({ label: words(String(r.template_type)), value: num(r.accounts) ?? 0 }));
          if (own.length) bars.push({ label: t("services.ownBuilds"), value: sum(own, "accounts") });
          return <BarList label={t("services.templatesQ")} unit="accounts" bars={bars.sort((a, b) => b.value - a.value)} />;
        }}
      </Ready>
    </Card>
  );
}

function CountCard() {
  const { t } = useTranslation();
  const v01 = useFigure("V01");
  const v02 = useFigure("V02");
  return (
    <Card question={t("services.servicesQ")} figures={["V01", "V02"]}>
      <Ready queries={[v01, v02]}>
        {() => {
          const r = objects(v02.data)[0];
          if (!r || !num(r.accounts)) return <Empty />;
          const rows = objects(v01.data);
          return (
            <>
              <p className="answer">
                {n(num(r.median_services), 1)} <small>{t("services.servicesTypicalUnit")}</small>
              </p>
              <p className="card-sub">{t("services.servicesSub", { count: num(r.accounts) ?? 0 })}</p>
              <div className="stat-row">
                <Stat value={n(sum(rows, "active_services"))} label={t("services.col.active")} />
                <Stat value={n(sum(rows, "inactive_services"))} label={t("services.col.inactive")} />
              </div>
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

/** How services came in (V11): from a catalogue template, the account's own in the console, or outside the console. */
function OriginCard() {
  const { t } = useTranslation();
  const v11 = useFigure("V11");
  return (
    <Card question={t("services.howQ")} figures={["V11", "V04"]}>
      <Ready queries={[v11]}>
        {() => {
          const rows = objects(v11.data);
          const total = sum(rows, "services");
          if (total === 0) return <Empty />;
          const order = ["from a template", "own, in the console", "outside the console"];
          return (
            <>
              <BarList
                label={t("services.howQ")}
                max={total}
                bars={rows
                  .sort((x, y) => order.indexOf(String(x.how)) - order.indexOf(String(y.how)))
                  .map((r) => ({
                    label: `${words(String(r.how))} · ${t("services.howAccounts", { count: num(r.services) ?? 0, accounts: n(num(r.accounts)) })}`,
                    value: num(r.services) ?? 0,
                    display: `${t("units.services", { count: num(r.services) ?? 0, formatted: n(num(r.services)) })} · ${pct((num(r.services) ?? 0) / total)}`,
                    tone: r.how === "outside the console" ? ("brand" as const) : undefined,
                  }))}
              />
              <p className="card-sub">{t("services.howNote")}</p>
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

function FeaturesCard() {
  const { t } = useTranslation();
  const v08 = useFigure("V08");
  const v09 = useFigure("V09");
  return (
    <Card question={t("services.featuresQ")} sub={t("services.featuresSub")} figures={["V08", "V09"]}>
      <Ready queries={[v08, v09]}>
        {() => {
          const rows = objects(v08.data);
          const online = single(v09.data, "online_payment_share");
          if (rows.length === 0 && online === null) return <Empty />;
          return (
            <>
              <BarList
                label={t("services.featuresQ")}
                max={1}
                bars={rows
                  .sort((a, b) => (num(b.share) ?? 0) - (num(a.share) ?? 0))
                  .map((r) => ({ label: words(String(r.feature)), value: num(r.share) ?? 0, display: pct(num(r.share)) }))}
              />
              {online !== null && (
                <div className="stat-row">
                  <Stat value={pct(online)} label={t("services.onlinePay")} />
                </div>
              )}
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

function PublishedCard() {
  const { t } = useTranslation();
  const v10 = useFigure("V10");
  return (
    <Card question={t("services.publishedQ")} figures={["V10"]}>
      <Ready queries={[v10]}>
        {() => {
          const rows = objects(v10.data).sort((a, b) => (num(b.published_services) ?? 0) - (num(a.published_services) ?? 0));
          if (rows.length === 0) return <Empty />;
          return (
            <BarList
              label={t("services.publishedQ")}
              unit="services"
              bars={rows.slice(0, 12).map((r) => ({
                label: String(r.account_id),
                value: num(r.published_services) ?? 0,
                to: `/accounts/${encodeURIComponent(String(r.account_id))}`,
              }))}
            />
          );
        }}
      </Ready>
    </Card>
  );
}

function ReuseCard() {
  const { t } = useTranslation();
  const v05 = useFigure("V05");
  return (
    <Card question={t("services.reuseQ")} figures={["V05"]}>
      <Ready queries={[v05]}>
        {() => {
          const rows = objects(v05.data);
          if (rows.length === 0) return <Empty>{t("services.reuseNone")}</Empty>;
          return (
            <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th scope="col">{t("services.col.account")}</th>
                  <th scope="col">{t("services.col.template")}</th>
                  <th scope="col" className="n">{t("services.col.services")}</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((r) => (
                  <tr key={`${r.account_id}-${r.template_type}`}>
                    <td>
                      <Link className="row-link" to={`/accounts/${encodeURIComponent(String(r.account_id))}`}>{String(r.account_id)}</Link>
                    </td>
                    <td>{words(String(r.template_type))}</td>
                    <td className="n">{n(num(r.services))}</td>
                  </tr>
                ))}
              </tbody>
            </table></div>
          );
        }}
      </Ready>
    </Card>
  );
}

/** Services published again after going live (V07), with which set-up steps were saved again (V12). */
function ChangesCard() {
  const { t } = useTranslation();
  const v07 = useFigure("V07");
  const v12 = useFigure("V12");
  return (
    <Card question={t("services.changesQ")} sub={t("services.changesSub")} figures={["V07", "V12"]}>
      <Ready queries={[v07, v12]}>
        {() => {
          const rows = objects(v07.data);
          const what = new Map<string, string[]>();
          for (const r of objects(v12.data)) {
            const k = `${r.account_id}|${r.service_id}`;
            const times = num(r.times) ?? 0;
            what.set(k, [...(what.get(k) ?? []), `${words(String(r.change))}${times > 1 ? ` ×${n(times)}` : ""}`]);
          }
          // A step saved again without a new publish still counts as a change after going live.
          const keys = new Set(rows.map((r) => `${r.account_id}|${r.service_id}`));
          const extra = [...what.keys()].filter((k) => !keys.has(k)).map((k) => {
            const [account_id, service_id] = k.split("|");
            return { account_id, service_id, changes_after_go_live: null };
          });
          const all = [...rows, ...extra];
          if (all.length === 0) return <Empty>{t("services.changesNone")}</Empty>;
          return (
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th scope="col">{t("services.col.account")}</th>
                    <th scope="col">{t("services.col.service")}</th>
                    <th scope="col" className="n">{t("services.col.changes")}</th>
                    <th scope="col">{t("services.col.what")}</th>
                  </tr>
                </thead>
                <tbody>
                  {all.map((r) => (
                    <tr key={`${r.account_id}-${r.service_id}`}>
                      <td>
                        <Link className="row-link" to={`/accounts/${encodeURIComponent(String(r.account_id))}`}>{String(r.account_id)}</Link>
                      </td>
                      <td>{String(r.service_id)}</td>
                      <td className="n">{r.changes_after_go_live == null ? t("services.notAgain") : n(num(r.changes_after_go_live))}</td>
                      <td>{(what.get(`${r.account_id}|${r.service_id}`) ?? []).join(", ") || t("services.noStepSaved")}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          );
        }}
      </Ready>
    </Card>
  );
}
