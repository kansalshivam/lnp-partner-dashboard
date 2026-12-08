import { useMemo } from "react";
import { useTranslation } from "react-i18next";
import { Link, useSearchParams } from "react-router-dom";
import { useDetail, useFigure } from "../api/hooks";
import { AccountBoard, useLicences, useOpenAccounts } from "../components/AccountBoard";
import { AccountTiles } from "../components/AccountTiles";
import { Empty, HowCounted, Ready } from "../components/ui";
import { byInstance, byUrgency, countBy, parseAccounts, type Account, type Status } from "../model/accounts";
import type { Licence } from "../model/licences";
import { objects } from "../model/table";
import { words } from "../model/format";

const FILTERS: (Status | "all")[] = ["all", "stalled", "settingUp", "live", "dormant"];

/** Filters kept in the address, so a filtered list can be shared as a link. */
export function useBoardFilters() {
  const [params, setParams] = useSearchParams();
  const set = (k: string, v: string) => {
    const next = new URLSearchParams(params);
    if (!v || v === "all") next.delete(k);
    else next.set(k, v);
    setParams(next, { replace: true });
  };
  return {
    status: (params.get("status") ?? "all") as Status | "all",
    q: params.get("q") ?? "",
    partner: params.get("partner") ?? "all",
    env: params.get("env") ?? "all",
    set,
  };
}

/** Accounts matching the status and the search (account, instance, or any of its licences by name or code). */
export function applyFilters(all: Account[], licences: Map<string, Licence[]>, status: Status | "all", q: string): Account[] {
  const s = q.trim().toLowerCase();
  return all
    .filter((a) => status === "all" || a.status === status)
    .filter(
      (a) =>
        !s ||
        a.id.toLowerCase().includes(s) ||
        a.instance.toLowerCase().includes(s) ||
        (licences.get(a.id) ?? []).some((l) => l.name.toLowerCase().includes(s) || l.id.toLowerCase().includes(s)),
    )
    .sort(byUrgency);
}

export function BoardToolbar({
  all,
  f,
  allClosed,
  setAll,
  partners,
  environments,
}: {
  all: Account[];
  f: ReturnType<typeof useBoardFilters>;
  allClosed: boolean;
  setAll: (closeAll: boolean) => void;
  partners?: string[];
  environments?: string[];
}) {
  const { t } = useTranslation();
  const counts = countBy(all, (a) => a.status);
  return (
    <div className="toolbar board-toolbar">
      {partners && partners.length > 1 && (
        <>
          <label className="visually-hidden" htmlFor="filter-partner">
            {t("board.filter.partner")}
          </label>
          <select id="filter-partner" className="select" value={f.partner} onChange={(e) => f.set("partner", e.target.value)}>
            <option value="all">{t("board.filter.allPartners")}</option>
            {partners.map((p) => (
              <option key={p} value={p}>
                {p}
              </option>
            ))}
          </select>
        </>
      )}
      {environments && environments.length > 1 && (
        <>
          <label className="visually-hidden" htmlFor="filter-env">
            {t("board.filter.environment")}
          </label>
          <select id="filter-env" className="select" value={f.env} onChange={(e) => f.set("env", e.target.value)}>
            <option value="all">{t("board.filter.allEnvironments")}</option>
            {environments.map((e) => (
              <option key={e} value={e}>
                {words(e)}
              </option>
            ))}
          </select>
        </>
      )}
      <label className="visually-hidden" htmlFor="filter-status">
        {t("board.col.status")}
      </label>
      <select id="filter-status" className="select" value={f.status} onChange={(e) => f.set("status", e.target.value)}>
        {FILTERS.map((s) => (
          <option key={s} value={s}>
            {s === "all" ? t("board.filter.allStatuses") : t(`status.${s}`)} ({s === "all" ? all.length : (counts.get(s) ?? 0)})
          </option>
        ))}
      </select>
      <label className="visually-hidden" htmlFor="account-search">
        {t("board.filter.search")}
      </label>
      <input
        id="account-search"
        className="search"
        type="search"
        placeholder={t("board.filter.search")}
        value={f.q}
        onChange={(e) => f.set("q", e.target.value)}
      />
      <button type="button" className="button button-quiet" onClick={() => setAll(!allClosed)}>
        {allClosed ? t("board.expandAll") : t("board.collapseAll")}
      </button>
    </div>
  );
}

export function Accounts({ egov }: { egov: boolean }) {
  const { t } = useTranslation();
  const accounts = useDetail("accounts");
  const a08 = useFigure("A08");
  const lic = useLicences();
  const f = useBoardFilters();
  const open = useOpenAccounts();
  const all = useMemo(() => parseAccounts(accounts.data), [accounts.data]);
  const envOf = useMemo(() => new Map(objects(a08.data).map((r) => [String(r.instance_id), String(r.environment)])), [a08.data]);
  // Partner and environment are chosen once for every page, in the bar at the top (components/ScopeBar.tsx).
  const inScope = all;

  return (
    <>
      <div className="page-head">
        <h1>{t("accounts.title")}</h1>
        <p>{t("accounts.lead")}</p>
      </div>
      <Ready queries={[accounts, ...lic.queries]} lines={6}>
        {() => {
          const licences = lic.data!;
          if (all.length === 0) return <Empty>{t("accounts.noAccounts")}</Empty>;
          const shown = applyFilters(inScope, licences, f.status, f.q);
          const groups = byInstance(shown);
          return (
            <>
              <AccountTiles accounts={inScope} licences={licences} />
              <section className="card" aria-label={t("accounts.title")}>
                <div className="card-head">
                  <BoardToolbar
                    all={inScope}
                    f={f}
                    allClosed={open.allClosed}
                    setAll={open.setAll}
                  />
                  <HowCounted figures={["O01", "S01", "S03", "A13", "O13"]} />
                </div>
                <p className="card-sub" aria-live="polite">
                  {t("accounts.count", { shown: shown.length, total: inScope.length })}
                </p>
                {shown.length === 0 ? (
                  <Empty>{t("accounts.empty")}</Empty>
                ) : (
                  groups.map(([instance, list]) => (
                    <div key={instance} className="board-group">
                      {(egov || groups.length > 1) && (
                        <div className="group-head">
                          <h2>
                            {egov ? <Link to={`/instances/${encodeURIComponent(instance)}`}>{instance || "—"}</Link> : instance || "—"}
                            {envOf.get(instance) && <span className="env-chip">{words(envOf.get(instance)!)}</span>}
                          </h2>
                          <span className="muted">
                            {t("accounts.instanceAccounts", { count: list.length, live: list.filter((a) => a.status === "live").length })}
                          </span>
                        </div>
                      )}
                      <AccountBoard accounts={list} licences={licences} open={open.isOpen} onToggle={open.toggle} />
                    </div>
                  ))
                )}
              </section>
            </>
          );
        }}
      </Ready>
    </>
  );
}
