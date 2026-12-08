import { useTranslation } from "react-i18next";
import { useFigure } from "../api/hooks";
import { forAccount, useAccountChoice } from "../components/AccountFilter";
import { BarList, Card, Empty, Ready, Stat } from "../components/ui";
import { groupSum, median, num, objects, sum } from "../model/table";
import { n, pct, words } from "../model/format";

/** What office staff do in the staff app, how often, and whether they can sign in. */
export function StaffCard() {
  const { t } = useTranslation();
  const u14 = useFigure("U14");
  const u15 = useFigure("U15");
  const u08 = useFigure("U08");
  const acct = useAccountChoice();
  return (
    <Card question={t("usage.staffWorkQ")} figures={["U14", "U15", "U08"]}>
      <Ready queries={[u14, u15, u08]}>
        {() => {
          const per = groupSum(forAccount(objects(u14.data), acct), "action", "actions");
          const weeklyDepth = median(forAccount(objects(u15.data), acct).map((r) => num(r.events_per_employee)).filter((v): v is number => v !== null));
          const ok = sum(forAccount(objects(u08.data), acct), "successful");
          const failed = sum(forAccount(objects(u08.data), acct), "failed");
          if (per.size === 0 && weeklyDepth === null) return <Empty />;
          return (
            <>
              <BarList
                label={t("usage.staffWorkQ")}
                bars={[...per.entries()].sort((a, b) => b[1] - a[1]).map(([a, v]) => ({ label: words(a), value: v }))}
              />
              <div className="stat-row">
                <Stat value={n(weeklyDepth, 1)} label={t("usage.perEmployee")} />
                {ok + failed > 0 && <Stat value={pct(ok / (ok + failed))} label={t("usage.signInRate")} />}
              </div>
            </>
          );
        }}
      </Ready>
    </Card>
  );
}
