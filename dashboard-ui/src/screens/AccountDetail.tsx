import { useTranslation } from "react-i18next";
import { Link, useParams } from "react-router-dom";
import { useDetail, useFigure, useMe } from "../api/hooks";
import { Card, Empty, Ready, Stat, StatusChip } from "../components/ui";
import { Crumbs } from "../components/Crumbs";
import { InstanceStatus } from "../components/InstanceStatus";
import { people, sumFor } from "../model/scope";
import { inferredSteps, nextStep, parseAccounts, parseServiceSteps, parseServices, serviceName, STEPS } from "../model/accounts";
import { objects } from "../model/table";
import { ago, date, n, words } from "../model/format";

export function AccountDetail() {
  const { t } = useTranslation();
  const { id = "" } = useParams();
  const accounts = useDetail("accounts", id);
  const services = useDetail("services", id);
  const steps = useDetail("service_steps", id);
  const o13 = useFigure("O13");
  const me = useMe();
  const u13 = useFigure("U13");
  const u16 = useFigure("U16");
  const u17 = useFigure("U17");

  return (
    <>
      <Ready queries={[accounts]} lines={3}>
        {() => {
          const a = parseAccounts(accounts.data)[0];
          if (!a) return <Empty>{t("account.notFound", { id })}</Empty>;
          const next = a.step < 6 ? t(`steps.${a.step + 1}`) : null;
          return (
            <>
              <Crumbs
                items={[
                  ...(me.data?.view === "egov" ? [{ label: t("nav.overview"), to: "/" }] : []),
                  { label: a.instance || "—", to: `/instances/${encodeURIComponent(a.instance)}` },
                  { label: a.id },
                ]}
              />
              <div className="page-head">
                <div style={{ display: "flex", gap: 12, alignItems: "center", flexWrap: "wrap" }}>
                  <h1>{a.id}</h1>
                  <StatusChip status={a.status} />
                </div>
                {a.country && <p>{t("account.country", { country: a.country })}</p>}
                <InstanceStatus instance={a.instance} />
              </div>
              {!a.stepTimes[0] && (
                <p className="why quiet" role="note">
                  {t("account.noHistory")}
                </p>
              )}
              {a.status === "stalled" && a.daysAtStep !== null && (
                <p className="why" role="note">
                  {next
                    ? t("account.stuckWhy", { days: n(a.daysAtStep), step: t(`steps.${a.step}`), next })
                    : t("account.stuckWhyLast", { days: n(a.daysAtStep), step: t(`steps.${a.step}`) })}
                </p>
              )}
              {a.status === "dormant" && a.daysSinceLastApplication !== null && (
                <p className="why quiet" role="note">
                  {t("account.quietWhy", { days: n(a.daysSinceLastApplication) })}
                </p>
              )}
              <Card question={t("account.journey")} figures={["O01"]}>
                <ol className="journey">
                  {STEPS.map((s, i) => {
                    const reached = s.n <= a.step;
                    const stuckHere = a.status === "stalled" && s.n === a.step;
                    const when = a.stepTimes[i];
                    return (
                      <li key={s.key} className={stuckHere ? "stuck" : reached ? "done" : ""}>
                        <span className="journey-name">{t(`steps.${s.n}`)}</span>
                        <span className="muted">
                          {reached
                            ? when
                              ? t("account.reachedOn", { date: date(when) })
                              : a.stepTimes[0]
                                ? t("account.reached")
                                : t("account.beforeTracking")
                            : t("account.notReached")}
                        </span>
                      </li>
                    );
                  })}
                </ol>
              </Card>
              <div className="grid grid-2 pair">
                <Card question={t("account.activity")} figures={["U01", "U03"]}>
                  <div className="stat-row">
                    <Stat value={n(a.applications)} label={t("account.applications")} />
                    <Stat value={n(a.certificates)} label={t("account.certificates")} />
                    <Stat value={a.lastApplicationAt ? ago(a.lastApplicationAt) : t("account.noneYet")} label={t("account.lastApplication")} />
                  </div>
                </Card>
                <Card question={t("usage.peopleQ")} sub={t("period.in.30")} figures={["U13", "U16", "U17"]}>
                  <Ready queries={[u13, u16, u17]}>
                    {() => (
                      <div className="stat-row">
                        <Stat value={people(sumFor(objects(u13.data), [a], "active_employees"), n)} label={t("usage.employees")} />
                        <Stat value={people(sumFor(objects(u16.data), [a], "active_admins"), n)} label={t("usage.admins")} />
                        <Stat value={people(sumFor(objects(u17.data), [a], "active_citizens"), n)} label={t("usage.citizens")} />
                      </div>
                    )}
                  </Ready>
                </Card>
              </div>
            </>
          );
        }}
      </Ready>
      <Card question={t("account.services")} figures={["O13", "V01", "U03"]}>
        <Ready queries={[services, steps, o13]} lines={4}>
          {() => {
            const list = parseServices(services.data);
            if (list.length === 0) return <Empty>{t("account.servicesNone")}</Empty>;
            const order = objects(o13.data).map((r) => String(r.step));
            const setupSteps = order.filter((s) => s !== "Template viewed");
            const reachedBy = new Map(parseServiceSteps(steps.data).map((s) => [s.service, s]));
            return (
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th scope="col">{t("account.serviceCol.service")}</th>
                      <th scope="col">{t("account.serviceCol.setup")}</th>
                      <th scope="col">{t("account.serviceCol.where")}</th>
                      <th scope="col" className="n">
                        {t("account.serviceCol.applications")}
                      </th>
                      <th scope="col" className="n">
                        {t("account.serviceCol.certificates")}
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {list.map((s) => {
                      const st = reachedBy.get(s.id);
                      const proven = st ? inferredSteps(order, st) : new Set<string>();
                      const isDone = (x: string) => !!st && (st.reached.has(x) || proven.has(x));
                      const done = setupSteps.filter(isDone).length;
                      const waiting = st ? nextStep(order, st) : null;
                      return (
                        <tr key={s.id}>
                          <td>
                            <Link className="row-link" to={`/accounts/${encodeURIComponent(id)}/services/${encodeURIComponent(s.id)}`}>
                              {serviceName(s, words)}
                            </Link>
                            {serviceName(s, words) !== s.id && <span className="muted"> · {s.id}</span>}
                          </td>
                          <td>
                            {st ? (
                              <span style={{ display: "inline-flex", gap: 8, alignItems: "center" }}>
                                <span className="track" role="img" aria-label={`${done} / ${setupSteps.length}`}>
                                  {setupSteps.map((x) => (
                                    <span key={x} className={isDone(x) ? "done" : ""} />
                                  ))}
                                </span>
                                <span className="num muted">
                                  {done}/{setupSteps.length}
                                </span>
                              </span>
                            ) : (
                              "—"
                            )}
                          </td>
                          <td>
                            {s.publishedAt
                              ? t("account.published", { date: date(s.publishedAt) })
                              : waiting
                                ? `${t("account.serviceCol.waiting")} ${words(waiting)}`
                                : s.applications > 0
                                  ? t("account.inUse")
                                  : "—"}
                          </td>
                          <td className="n">{n(s.applications)}</td>
                          <td className="n">{n(s.certificates)}</td>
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
    </>
  );
}
