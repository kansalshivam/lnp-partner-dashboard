import { useTranslation } from "react-i18next";
import { Link } from "react-router-dom";
import { useDetail, useFigure, useRegistry, useSettings } from "../api/hooks";
import { parseAccounts } from "../model/accounts";
import { registryRows } from "../model/selection";
import { objects } from "../model/table";
import { words } from "../model/format";
import { Empty, HowCounted, Ready } from "./ui";

/**
 * The attention list (S08): stuck accounts grouped by the partner they belong to, issues marked as needing eGov,
 * silent instances. The info button says how "stuck" is worked out (S01) and from which events.
 */
export function Attention() {
  const { t } = useTranslation();
  const s08 = useFigure("S08");
  const settings = useSettings();
  const accounts = useDetail("accounts");
  const reg = useRegistry();
  const MAX = 8;
  return (
    <section className="card" aria-labelledby="attention">
      <div className="card-head">
        <h2 id="attention">{t("overview.attention")}</h2>
        <HowCounted figures={["S01", "S08", "A08"]} />
      </div>
      <Ready queries={[s08, settings, accounts, reg]}>
        {() => {
          const rows = objects(s08.data);
          if (rows.length === 0) return <Empty>{t("overview.attentionNone")}</Empty>;
          const instanceOf = new Map(parseAccounts(accounts.data).map((a) => [a.id, a.instance]));
          const partnerOf = new Map(registryRows(reg.data).map((r) => [r.instance, r.partner]));
          const partner = (account: string) => partnerOf.get(instanceOf.get(account) ?? "") ?? instanceOf.get(account) ?? "—";
          const groups = new Map<string, string[]>();
          for (const r of rows) groups.set(String(r.item), [...(groups.get(String(r.item)) ?? []), String(r.subject)]);
          const label: Record<string, string> = {
            stalled: t("overview.attentionStalled", { days: settings.data!.stallDays }),
            "needs eGov": t("overview.attentionNeedsEgov"),
            "instance silent": t("overview.attentionSilent"),
          };
          const chip = (s: string) => (
            <Link key={s} to={`/accounts/${encodeURIComponent(s)}`} className="chip chip-stalled">
              {s}
            </Link>
          );
          return (
            <ul className="attention-list">
              {[...groups.entries()].map(([item, subjects]) => (
                <li key={item}>
                  <strong>{label[item] ?? words(item)}</strong>
                  {item === "instance silent" ? (
                    <span className="subjects">
                      {subjects.map((s) => (
                        <span key={s} className="chip">
                          {s}
                        </span>
                      ))}
                    </span>
                  ) : (
                    <span className="subjects-by-partner">
                      {[...subjects.reduce((m, s) => m.set(partner(s), [...(m.get(partner(s)) ?? []), s]), new Map<string, string[]>()).entries()]
                        .sort((a, b) => b[1].length - a[1].length)
                        .map(([p, list]) => (
                          <span key={p} className="subjects">
                            <span className="subjects-partner">{t("overview.attentionByPartner", { partner: p })}</span>
                            {list.slice(0, MAX).map(chip)}
                            {list.length > MAX && item === "stalled" && (
                              <Link to="/accounts?status=stalled">{t("overview.seeAll", { count: list.length })}</Link>
                            )}
                            {list.length > MAX && item !== "stalled" && <span className="muted">+{list.length - MAX}</span>}
                          </span>
                        ))}
                    </span>
                  )}
                </li>
              ))}
            </ul>
          );
        }}
      </Ready>
    </section>
  );
}
