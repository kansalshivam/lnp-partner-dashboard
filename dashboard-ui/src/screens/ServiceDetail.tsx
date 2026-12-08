import { useTranslation } from "react-i18next";
import { FlowGrid } from "../components/FlowGrid";
import { useParams } from "react-router-dom";
import { Check } from "lucide-react";
import { useDetail, useFigure, useMe } from "../api/hooks";
import { Card, Empty, Ready, Stat } from "../components/ui";
import { Crumbs } from "../components/Crumbs";
import { WeeklyColumns } from "../components/WeeklyColumns";
import { inferredSteps, nextStep, parseAccounts, parseServiceSteps, parseServices, serviceName } from "../model/accounts";
import { num, objects } from "../model/table";
import { weekly } from "../model/weeks";
import { ago, date, n, words } from "../model/format";

/** One licence of one account (R12.1d): is it set up, and is it used? */
export function ServiceDetail() {
  const { t } = useTranslation();
  const { id = "", sid = "" } = useParams();
  const me = useMe();
  const accounts = useDetail("accounts", id);
  const services = useDetail("services", id);
  const steps = useDetail("service_steps", id);
  const o13 = useFigure("O13");
  const u01 = useFigure("U01");
  return (
    <Ready queries={[accounts, services, steps, o13, u01]} lines={4}>
      {() => {
        const account = parseAccounts(accounts.data)[0];
        const s = parseServices(services.data).find((x) => x.id === sid);
        if (!account || !s) return <Empty>{t("service.notFound", { id: sid })}</Empty>;
        const order = objects(o13.data).map((r) => String(r.step)).filter((x) => x !== "Template viewed");
        const st = parseServiceSteps(steps.data).find((x) => x.service === sid);
        const waiting = st ? nextStep(["Template viewed", ...order], st) : null;
        const days = objects(u01.data)
          .filter((r) => r.account_id === id && r.certificate_type_code === sid)
          .map((r) => ({ day: String(r.day), applications: num(r.applications) ?? 0 }));
        const name = serviceName(s, words);
        return (
          <>
            <Crumbs
              items={[
                ...(me.data?.view === "egov" ? [{ label: t("nav.overview"), to: "/" }] : []),
                { label: account.instance, to: `/instances/${encodeURIComponent(account.instance)}` },
                { label: account.id, to: `/accounts/${encodeURIComponent(account.id)}` },
                { label: name },
              ]}
            />
            <div className="page-head">
              <h1>{name}</h1>
              <p>
                {[
                  s.publishedAt ? t("account.published", { date: date(s.publishedAt) }) : waiting ? `${t("account.serviceCol.waiting")} ${words(waiting)}` : null,
                  s.template && s.template !== s.id ? t("service.fromTemplate", { template: words(s.template) }) : t("service.ownBuild"),
                ]
                  .filter(Boolean)
                  .join(" · ")}
              </p>
            </div>
            <FlowGrid>
              <Card question={t("service.setupQ")} figures={["O13", "O07", "O11"]}>
                {order.length === 0 ? (
                  // Set up before data collection began, or outside the admin console: no steps to show, not an empty box.
                  <Empty>{t("service.noSetupRecord")}</Empty>
                ) : (
                <ol className="step-list" style={{ marginLeft: 0 }}>
                  {order.map((x) => {
                    const inferred = st ? inferredSteps(["Template viewed", ...order], st).has(x) : false;
                    const has = (st?.reached.has(x) ?? false) || inferred;
                    const when = st?.reached.get(x);
                    const here = !s.publishedAt && x === waiting;
                    return (
                      <li key={x} className={has ? "done" : here ? "here" : ""}>
                        <span className="step-mark" aria-hidden>{has ? <Check size={14} /> : null}</span>
                        <span>{words(x)}</span>
                        <span className="muted">
                          {has ? (when ? date(when) : inferred ? t("board.doneNoRecord") : t("account.reached")) : here ? t("account.waitingHere") : t("account.notReached")}
                        </span>
                      </li>
                    );
                  })}
                </ol>
                )}
              </Card>
              <Card question={t("service.useQ")} figures={["U01", "U03"]}>
                <div className="stat-row">
                  <Stat value={n(s.applications)} label={t("account.applications")} />
                  <Stat value={n(s.certificates)} label={t("account.certificates")} />
                  <Stat value={s.lastApplicationAt ? ago(s.lastApplicationAt) : t("account.noneYet")} label={t("account.lastApplication")} />
                </div>
                {days.length > 0 ? <WeeklyColumns weeks={weekly(days)} label={t("usage.perWeek")} /> : <Empty>{t("service.noApplications")}</Empty>}
              </Card>
            </FlowGrid>
            <Card question={t("citizens.funnelQ")} figures={["U06", "U07"]}>
              <Empty>{t("service.journeyNotYet")}</Empty>
            </Card>
          </>
        );
      }}
    </Ready>
  );
}
