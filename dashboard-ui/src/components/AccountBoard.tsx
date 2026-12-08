import { Fragment, useMemo, useState } from "react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router-dom";
import { ChevronRight, TriangleAlert } from "lucide-react";
import { useDetail, useFigure, useSettings } from "../api/hooks";
import { parseServiceSteps, parseServices, type Account } from "../model/accounts";
import { licencesByAccount, type Licence } from "../model/licences";
import { objects } from "../model/table";
import { ago, date, n, words } from "../model/format";
import { LicenceSteps } from "./LicenceSteps";
import { StatusChip, Track } from "./ui";

/**
 * The licences of every account, from the services and service-steps lists and the admin funnel's step order (O13),
 * with eGov's stall setting for "stuck". One query each per scope, shared by every page that shows accounts.
 */
export function useLicences() {
  const services = useDetail("services");
  const steps = useDetail("service_steps");
  const o13 = useFigure("O13");
  const settings = useSettings();
  const queries = [services, steps, o13, settings];
  const data = useMemo(() => {
    if (!services.data || !steps.data || !o13.data || !settings.data) return null;
    const order = objects(o13.data).map((r) => String(r.step)).filter((x) => x !== "Template viewed");
    return licencesByAccount(parseServices(services.data), parseServiceSteps(steps.data), order, settings.data.stallDays, new Date(), words);
  }, [services.data, steps.data, o13.data, settings.data]);
  return { queries, data };
}

/**
 * Accounts stacked with their licences listed underneath (account, its licences, a licence's
 * steps): where each licence waits and for how long is readable without a click; a licence opens to its set-up steps
 * with the date each was reached and the time it took. Accounts are given most urgent first.
 */
export function AccountBoard({
  accounts,
  licences,
  open,
  onToggle,
}: {
  accounts: Account[];
  licences: Map<string, Licence[]>;
  open: (id: string) => boolean;
  onToggle: (id: string) => void;
}) {
  return (
    <div className="board">
      {accounts.map((a) => (
        <AccountBlock key={a.id} account={a} licences={licences.get(a.id) ?? []} open={open(a.id)} onToggle={() => onToggle(a.id)} />
      ))}
    </div>
  );
}

function AccountBlock({ account: a, licences, open, onToggle }: { account: Account; licences: Licence[]; open: boolean; onToggle: () => void }) {
  const { t } = useTranslation();
  const inUse = licences.filter((l) => l.status === "live").length;
  const stuck = licences.filter((l) => l.status === "stalled").length;
  const bodyId = `acct-${a.id}`;
  const shown = open && licences.length > 0;
  return (
    <section className={`acct ${shown ? "is-open" : ""}`} aria-label={a.id}>
      <div className="acct-head">
        {licences.length > 0 ? (
          <button
            type="button"
            className="row-toggle"
            aria-expanded={open}
            aria-controls={bodyId}
            aria-label={t("board.toggleAccount", { account: a.id })}
            onClick={onToggle}
          >
            <ChevronRight size={16} aria-hidden className="chev" />
          </button>
        ) : (
          <span aria-hidden />
        )}
        <span className="acct-name">
          <Link className="row-link" to={`/accounts/${encodeURIComponent(a.id)}`}>
            {a.id}
          </Link>
          {a.country && <span className="muted"> · {a.country}</span>}
        </span>
        <span className="acct-step">{t(`steps.${a.step}`)}</span>
        <Track step={a.step} stuck={a.status === "stalled"} />
        <span className="acct-time muted">
          {a.daysAtStep !== null
            ? t("board.days", { count: a.daysAtStep, formatted: n(a.daysAtStep) })
            : a.lastApplicationAt
              ? ago(a.lastApplicationAt)
              : ""}
        </span>
        <span className="acct-sum muted">
          {licences.length === 0 ? t("board.noLicences") : t("board.licences", { count: licences.length })}
          {inUse > 0 && <> · {t("board.inUse", { count: inUse })}</>}
          {stuck > 0 && (
            <>
              {" · "}
              <span className="text-danger">{t("board.stuck", { count: stuck })}</span>
            </>
          )}
        </span>
        <StatusChip status={a.status} />
      </div>
      {shown && (
        <div id={bodyId} className="acct-body">
          <LicenceTable account={a.id} licences={licences} />
        </div>
      )}
    </section>
  );
}

function LicenceTable({ account, licences }: { account: string; licences: Licence[] }) {
  const { t } = useTranslation();
  const [open, setOpen] = useState<string | null>(null);
  return (
    <div className="lic-wrap">
      <table className="lic-table">
        <caption className="visually-hidden">{t("board.licences", { count: licences.length })}</caption>
        {/* Fixed column widths, so the licence columns line up from one account to the next. */}
        <colgroup>
          <col className="c-licence" />
          <col className="c-where" />
          <col className="c-time" />
          <col className="c-setup" />
          <col className="c-apps" />
          <col className="c-status" />
        </colgroup>
        <thead>
          <tr>
            <th scope="col">{t("board.col.licence")}</th>
            <th scope="col">{t("board.col.where")}</th>
            <th scope="col" className="n">
              {t("board.col.time")}
            </th>
            <th scope="col">{t("board.col.setup")}</th>
            <th scope="col" className="n">
              {t("board.col.applications")}
            </th>
            <th scope="col">{t("board.col.status")}</th>
          </tr>
        </thead>
        <tbody>
          {licences.map((l) => {
            const isOpen = open === l.id;
            return (
              <Fragment key={l.id}>
                <tr className={isOpen ? "is-open" : ""}>
                  <td>
                    <button
                      type="button"
                      className="row-toggle"
                      aria-expanded={isOpen}
                      aria-label={t("board.toggleLicence", { licence: l.name })}
                      onClick={() => setOpen(isOpen ? null : l.id)}
                    >
                      <ChevronRight size={16} aria-hidden className="chev" />
                    </button>
                    <span className="lic-name">
                      {l.name}
                      {l.name !== l.id && <span className="lic-code">{l.id}</span>}
                    </span>
                  </td>
                  <td className={l.status === "stalled" ? "text-danger" : ""}>
                    {l.publishedAt
                      ? t("board.published", { date: date(l.publishedAt) })
                      : l.waiting
                        ? t("board.next", { action: t(`board.action.${l.waiting}`, { defaultValue: words(l.waiting).toLowerCase() }) })
                        : l.applications > 0
                          ? t("account.inUse")
                          : "—"}
                  </td>
                  <td className={`n ${l.status === "stalled" ? "text-danger" : ""}`} data-empty={l.daysWaiting === null || undefined}>
                    {l.daysWaiting === null ? (
                      "—"
                    ) : (
                      <>
                        {t("board.days", { count: l.daysWaiting, formatted: n(l.daysWaiting) })}
                        {l.status === "stalled" && <TriangleAlert size={14} aria-hidden className="inline-icon" />}
                      </>
                    )}
                  </td>
                  <td>
                    {l.steps.length === 0 ? (
                      // Added before set-up tracking began, or no screen events for it yet: nothing to show, not "0 of 0".
                      <span className="num muted">—</span>
                    ) : (
                      <span className="lic-setup">
                        <span className="track" role="img" aria-label={`${l.done} / ${l.steps.length}`}>
                          {l.steps.map((s) => (
                            <span key={s.step} className={s.reached ? "done" : s.here && l.status === "stalled" ? "stuck" : s.here ? "here" : ""} />
                          ))}
                        </span>
                        <span className="num muted">
                          {l.done}/{l.steps.length}
                        </span>
                      </span>
                    )}
                  </td>
                  <td className="n">{n(l.applications)}</td>
                  <td>
                    <span className={`chip chip-lic-${l.status}`}>
                      <span className="chip-dot" aria-hidden />
                      {t(`board.licenceStatus.${l.status}`)}
                    </span>
                  </td>
                </tr>
                {isOpen && (
                  <tr className="expand-row">
                    <td colSpan={6}>
                      <LicenceSteps account={account} licence={l} />
                    </td>
                  </tr>
                )}
              </Fragment>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}

/**
 * Opens every account by default on a laptop; a reader closes the ones they are done with. On
 * a phone accounts start closed: each row already shows the step, the days and the status, and thirty open accounts
 * would be a page many screens long.
 */
export function useOpenAccounts() {
  const [closed, setClosed] = useState<Set<string>>(new Set());
  const [allClosed, setAllClosed] = useState(() => typeof window !== "undefined" && window.matchMedia?.("(max-width: 760px)").matches === true);
  return {
    isOpen: (id: string) => (allClosed ? closed.has(id) : !closed.has(id)),
    toggle: (id: string) =>
      setClosed((c) => {
        const next = new Set(c);
        if (next.has(id)) next.delete(id);
        else next.add(id);
        return next;
      }),
    allClosed,
    setAll: (closeAll: boolean) => {
      setAllClosed(closeAll);
      setClosed(new Set());
    },
  };
}

