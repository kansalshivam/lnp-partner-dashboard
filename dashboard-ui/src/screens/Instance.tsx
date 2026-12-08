import { useMemo } from "react";
import { FlowGrid } from "../components/FlowGrid";
import { useTranslation } from "react-i18next";
import { Link, useParams } from "react-router-dom";
import { useDetail, useFigure, useMe, useSettings } from "../api/hooks";
import { BarList, Card, Empty, HowCounted, Ready } from "../components/ui";
import { Crumbs } from "../components/Crumbs";
import { InstanceStatus } from "../components/InstanceStatus";
import { AccountBoard, useLicences, useOpenAccounts } from "../components/AccountBoard";
import { AccountTiles } from "../components/AccountTiles";
import { applyFilters, BoardToolbar, useBoardFilters } from "./Accounts";
import { byUrgency, parseAccounts, parseServiceSteps } from "../model/accounts";
import { median, num, objects } from "../model/table";
import { n, pct, words } from "../model/format";

/**
 * One partner instance: four numbers, then its accounts with their licences listed underneath (most urgent first),
 * how fast they go live, where set-up stops.
 */
export function Instance({ egov }: { egov: boolean }) {
  const { t } = useTranslation();
  const { id = "" } = useParams();
  const accounts = useDetail("accounts");
  const lic = useLicences();
  const f = useBoardFilters();
  const open = useOpenAccounts();
  const me = useMe();
  const mine = useMemo(() => parseAccounts(accounts.data).filter((a) => a.instance === id).sort(byUrgency), [accounts.data, id]);
  // A partner opening another partner's address: say it is outside their login, never "no accounts" (which would read
  // as a fact about that partner). The service refuses the data either way.
  if (!egov && me.data && !me.data.instances.includes(id)) {
    return (
      <div className="page-head">
        <h1>{t("instance.notYours")}</h1>
        <p>{t("instance.notYoursSub")}</p>
        <Link className="open-link" to="/">
          {t("instance.backToYours")}
        </Link>
      </div>
    );
  }
  return (
    <>
      {egov && <Crumbs items={[{ label: t("nav.overview"), to: "/" }, { label: id }]} />}
      <div className="page-head">
        <h1>{id}</h1>
        <InstanceStatus instance={id} />
      </div>
      <Ready queries={[accounts, ...lic.queries]} lines={3}>
        {() => {
          if (mine.length === 0) return <Empty>{t("instance.none")}</Empty>;
          const licences = lic.data!;
          const shown = applyFilters(mine, licences, f.status, f.q);
          return (
            <>
              <AccountTiles accounts={mine} licences={licences} />
              <section className="card" aria-label={t("accounts.title")}>
                <div className="card-head">
                  <h2>{t("instance.accountsQ")}</h2>
                  <HowCounted figures={["O01", "S01", "S03", "A13", "O13"]} />
                </div>
                <p className="card-sub">{t("instance.accountsSub")}</p>
                <BoardToolbar all={mine} f={f} allClosed={open.allClosed} setAll={open.setAll} />
                {shown.length === 0 ? (
                  <Empty>{t("accounts.empty")}</Empty>
                ) : (
                  <AccountBoard accounts={shown} licences={licences} open={open.isOpen} onToggle={open.toggle} />
                )}
              </section>
              <FlowGrid>
                <GoLiveCard instance={id} />
                <SetupCard ids={mine.map((a) => a.id)} />
              </FlowGrid>
            </>
          );
        }}
      </Ready>
    </>
  );
}

function GoLiveCard({ instance }: { instance: string }) {
  const { t } = useTranslation();
  const settings = useSettings();
  const o14 = useFigure("O14");
  const o06 = useFigure("O06");
  const accounts = useDetail("accounts");
  return (
    <Card question={t("overview.q.speed")} figures={["O14", "O06"]}>
      <Ready queries={[settings, o14, o06, accounts]}>
        {() => {
          const row = objects(o14.data).find((r) => r.scope === instance);
          const ids = new Set(parseAccounts(accounts.data).filter((a) => a.instance === instance).map((a) => a.id));
          const days = objects(o06.data).filter((r) => ids.has(String(r.account_id))).map((r) => num(r.business_days)).filter((v): v is number => v !== null);
          if (!row && days.length === 0) return <Empty>{t("instance.noneLive")}</Empty>;
          const typical = row ? num(row.median_days) : median(days);
          const target = settings.data!.targetBusinessDays;
          const within = days.filter((d) => d <= target).length;
          return (
            <>
              <p className="answer">
                {n(typical, 1)} <small>{t(typical === 1 ? "overview.a.speedUnitOne" : "overview.a.speedUnit")}</small>
              </p>
              <p className="card-sub">{t("instance.cases", { count: row ? (num(row.cases) ?? days.length) : days.length })}</p>
              {days.length > 0 && <p>{t("instance.withinTarget", { share: pct(within / days.length), target })}</p>}
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

/** Where services of this instance's accounts stop in the admin console, from the service steps list. */
function SetupCard({ ids }: { ids: string[] }) {
  const { t } = useTranslation();
  const steps = useDetail("service_steps");
  const o13 = useFigure("O13");
  return (
    <Card question={t("goingLive.adminQ")} sub={t("goingLive.adminSub")} figures={["O13"]}>
      <Ready queries={[steps, o13]}>
        {() => {
          const set = new Set(ids);
          const services = parseServiceSteps(steps.data).filter((s) => set.has(s.account));
          if (services.length === 0) return <Empty>{t("account.servicesNone")}</Empty>;
          const order = objects(o13.data).map((r) => String(r.step)).filter((x) => x !== "Template viewed");
          return (
            <BarList
              label={t("goingLive.adminQ")}
              unit="services"
              max={services.length}
              bars={order.map((x) => ({ label: words(x), value: services.filter((s) => s.reached.has(x)).length }))}
            />
          );
        }}
      </Ready>
    </Card>
  );
}
