import { useTranslation } from "react-i18next";
import { useSearchParams } from "react-router-dom";
import { useDetail } from "../api/hooks";
import { parseAccounts } from "../model/accounts";

/**
 * The account chosen on Going live and Use after going live.
 * Kept in the address (?account=…), so a filtered page can be shared. The partner and environment above it still decide
 * which accounts are offered; the service checks every request against the login, so a choice can only narrow it.
 */
export function useAccountChoice(): string | null {
  const [params] = useSearchParams();
  const a = params.get("account");
  return a && a.trim() ? a : null;
}

/** Rows of a per-account figure, narrowed to the chosen account (all rows when none is chosen). */
export function forAccount<T extends Record<string, unknown>>(rows: T[], account: string | null): T[] {
  return account ? rows.filter((r) => String(r.account_id) === account) : rows;
}

export function AccountFilter() {
  const { t } = useTranslation();
  const accounts = useDetail("accounts");
  const [params, setParams] = useSearchParams();
  const chosen = params.get("account") ?? "";
  const ids = parseAccounts(accounts.data)
    .map((a) => a.id)
    .sort((a, b) => a.localeCompare(b));
  const choose = (v: string) => {
    const next = new URLSearchParams(params);
    if (v) next.set("account", v);
    else next.delete("account");
    setParams(next, { replace: true });
  };
  return (
    <div className="account-filter" role="group" aria-label={t("accountFilter.label")}
      style={{ display: "flex", flexWrap: "wrap", gap: 8, alignItems: "center", margin: "-8px 0 16px" }}>
      <label className="muted" htmlFor="account-filter">
        {t("accountFilter.label")}
      </label>
      <select id="account-filter" className="select" value={chosen} onChange={(e) => choose(e.target.value)}>
        <option value="">{t("accountFilter.all", { count: ids.length })}</option>
        {chosen && !ids.includes(chosen) && <option value={chosen}>{chosen}</option>}
        {ids.map((id) => (
          <option key={id} value={id}>
            {id}
          </option>
        ))}
      </select>
      {chosen && <span className="muted">{t("accountFilter.note", { account: chosen })}</span>}
    </div>
  );
}
