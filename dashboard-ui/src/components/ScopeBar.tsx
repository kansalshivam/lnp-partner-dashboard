import { useTranslation } from "react-i18next";
import { useRegistry, useSettings } from "../api/hooks";
import { choices, registryRows, setSelection, useSelection } from "../model/selection";
import { headlineWords, words } from "../model/format";

/**
 * The partner and environment every figure on the page is for. With no environment chosen, set-up counts in every
 * environment and use (applications, people, payments) in production; with one chosen, everything is from it.
 */
export function ScopeBar({ egov }: { egov: boolean }) {
  const { t } = useTranslation();
  const sel = useSelection();
  const reg = useRegistry();
  const settings = useSettings();
  const rows = registryRows(reg.data);
  const { partners, environments } = choices(rows, sel.partner);
  // A partner choice only when there is something to choose between (two or more partners): a switch that changes
  // nothing is never shown.
  const showPartner = egov && partners.length > 1;
  const showEnv = environments.length > 1 || sel.env !== "all";
  if (!showPartner && !showEnv) return null; // nothing to choose: no bar at all, as before
  const choosePartner = (partner: string) => {
    const envs = choices(rows, partner).environments;
    setSelection({ partner, env: envs.includes(sel.env) ? sel.env : "all" });
  };
  return (
    <div className="scope-bar" role="group" aria-label={t("scope.label")}>
      <span className="scope-label">{t("scope.showing")}</span>
      {showPartner && (
        <>
          <label className="visually-hidden" htmlFor="scope-partner">
            {t("board.filter.partner")}
          </label>
          <select id="scope-partner" className="select" value={sel.partner} onChange={(e) => choosePartner(e.target.value)}>
            <option value="all">{t("scope.allPartners")}</option>
            {partners.map((p) => (
              <option key={p} value={p}>
                {p}
              </option>
            ))}
          </select>
        </>
      )}
      {showEnv && (
        <>
          <label className="visually-hidden" htmlFor="scope-env">
            {t("board.filter.environment")}
          </label>
          <select id="scope-env" className="select" value={sel.env} onChange={(e) => setSelection({ ...sel, env: e.target.value })}>
            <option value="all">{t("scope.allEnvironments")}</option>
            {environments.map((e) => (
              <option key={e} value={e}>
                {words(e)}
              </option>
            ))}
          </select>
        </>
      )}
      <span className="scope-note">
        {sel.env === "all" ? t("scope.noteAll", { env: headlineWords(settings.data?.headlineEnvironment) }) : t("scope.noteOne", { env: words(sel.env) })}
      </span>
    </div>
  );
}
