import { useTranslation } from "react-i18next";
import { Link } from "react-router-dom";
import { useFigure } from "../api/hooks";
import { num, objects } from "../model/table";
import { n, words } from "../model/format";
import { Card, Empty, Ready } from "./ui";

/**
 * Set-up and go-live per partner and environment side by side (E03), and the accounts that published a service in a
 * sandbox or UAT but have no application in production yet (E04): where UAT work happens but go-live stalls.
 */
export function EnvironmentsCard() {
  const { t } = useTranslation();
  const e03 = useFigure("E03");
  const e04 = useFigure("E04");
  return (
    <Card question={t("overview.envQ")} sub={t("overview.envSub")} figures={["E03", "E04"]}>
      <Ready queries={[e03, e04]} lines={3}>
        {() => {
          const rows = objects(e03.data);
          if (rows.length === 0) return <Empty />;
          const waiting = objects(e04.data);
          const byPartner = new Map<string, string[]>();
          for (const r of waiting) byPartner.set(String(r.partner), [...new Set([...(byPartner.get(String(r.partner)) ?? []), String(r.account_id)])]);
          return (
            <>
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th scope="col">{t("overview.partnerCol")}</th>
                      <th scope="col">{t("overview.envCol")}</th>
                      <th scope="col" className="n">{t("overview.envAccounts")}</th>
                      <th scope="col" className="n">{t("overview.envPublished")}</th>
                      <th scope="col" className="n">{t("overview.envApplications")}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {rows.map((r) => (
                      <tr key={`${r.partner}-${r.environment}`}>
                        <td>{String(r.partner)}</td>
                        <td>
                          <span className="env-chip">{words(String(r.environment))}</span>
                        </td>
                        <td className="n">{n(num(r.accounts))}</td>
                        <td className="n">{n(num(r.accounts_published))}</td>
                        <td className="n">{n(num(r.accounts_with_applications))}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <h3 className="sub-head">{t("overview.notLiveTitle")}</h3>
              {byPartner.size === 0 ? (
                <Empty>{t("overview.notLiveNone")}</Empty>
              ) : (
                <ul className="attention-list">
                  {[...byPartner.entries()].map(([p, list]) => (
                    <li key={p}>
                      <strong>
                        {p} · {t("overview.notLiveCount", { count: list.length })}
                      </strong>
                      <span className="subjects">
                        {list.slice(0, 12).map((a) => (
                          <Link key={a} to={`/accounts/${encodeURIComponent(a)}`} className="chip chip-stalled">
                            {a}
                          </Link>
                        ))}
                        {list.length > 12 && <span className="muted">+{list.length - 12}</span>}
                      </span>
                    </li>
                  ))}
                </ul>
              )}
            </>
          );
        }}
      </Ready>
    </Card>
  );
}
