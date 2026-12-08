import { useTranslation } from "react-i18next";
import { Link } from "react-router-dom";
import { ArrowRight, Check } from "lucide-react";
import { useSettings } from "../api/hooks";
import type { Licence } from "../model/licences";
import { date, n, words } from "../model/format";

/** A licence's admin set-up steps, opened in place: when each was reached, how long it took, where it waits. */
export function LicenceSteps({ account, licence: l }: { account: string; licence: Licence }) {
  const { t } = useTranslation();
  const limit = useSettings().data?.stallDays;
  return (
    <div className="lic-steps">
      <table className="steps-table">
        <caption className="visually-hidden">{t("board.toggleLicence", { licence: l.name })}</caption>
        <thead>
          <tr>
            <th scope="col">{t("board.stepsCol.step")}</th>
            <th scope="col">{t("board.stepsCol.reached")}</th>
            <th scope="col" className="n">
              {t("board.stepsCol.took")}
            </th>
          </tr>
        </thead>
        <tbody>
          {l.steps.map((s, i) => (
            <tr key={s.step} className={s.reached ? "done" : s.here ? (l.status === "stalled" ? "here stuck" : "here") : "todo"}>
              <td>
                <span className="step-cell">
                  <span className="step-mark" aria-hidden>
                    {s.reached ? <Check size={12} /> : i + 1}
                  </span>
                  {words(s.step)}
                </span>
              </td>
              <td>
                {s.reached
                  ? s.at
                    ? date(s.at)
                    : s.inferred
                      ? <span title={t("board.doneNoRecordWhy")}>{t("board.doneNoRecord")}</span>
                      : t("account.reached")
                  : s.here
                    ? t("board.waitingHere")
                    : t("board.notReached")}
              </td>
              <td className="n">
                {s.reached && s.took !== null
                  ? s.took === 0
                    ? t("board.sameDay")
                    : t("board.days", { count: s.took, formatted: n(s.took) })
                  : s.here && l.daysWaiting !== null
                    ? t("board.days", { count: l.daysWaiting, formatted: n(l.daysWaiting) })
                    : "—"}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      {l.status === "stalled" && l.waiting && limit !== undefined && (
        <p className="why">{t("board.stuckWhy", { step: words(l.waiting), days: l.daysWaiting, limit })}</p>
      )}
      <Link className="open-link" to={`/accounts/${encodeURIComponent(account)}/services/${encodeURIComponent(l.id)}`}>
        {t("board.openLicence")} <ArrowRight size={16} aria-hidden />
      </Link>
    </div>
  );
}
