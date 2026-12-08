import { useTranslation } from "react-i18next";
import { FlowGrid } from "../components/FlowGrid";
import { useFigure } from "../api/hooks";
import { Card, Empty, Funnel, Ready, Stat } from "../components/ui";
import { num, objects, sum } from "../model/table";
import { n, pct, seconds, words } from "../model/format";

export function Citizens() {
  const { t } = useTranslation();
  return (
    <>
      <div className="page-head">
        <h1>{t("citizens.title")}</h1>
        <p>{t("citizens.lead")}</p>
      </div>
      <FlowGrid>
        <JourneyCard />
        <FormCard />
        <TimeCard />
        <RateCard id="U11" q="selfQ" sub="selfSub" a="citizen" b="counter_assisted" target="selfTarget" />
        <RateCard id="U09" q="paymentQ" sub="paymentSub" a="completed" b="attempted" ofTotal />
        <VerifyCard />
      </FlowGrid>
    </>
  );
}

const dropText = (t: (k: string, o?: Record<string, unknown>) => string) => (lost: number, share: number) =>
  lost > 0 ? `${t("citizens.dropAt", { count: lost })} · ${pct(share)}` : "—";

function JourneyCard() {
  const { t } = useTranslation();
  const u06 = useFigure("U06");
  const u19 = useFigure("U19", "all");
  return (
    <Card question={t("citizens.funnelQ")} sub={t("citizens.funnelSub")} figures={["U06", "U19"]}>
      <Ready queries={[u06, u19]} lines={5}>
        {() => {
          const steps = objects(u06.data)
            .sort((a, b) => Number(a.n) - Number(b.n))
            .map((r) => ({ label: words(String(r.step)), value: num(r.sessions) ?? 0 }));
          if (steps.length === 0) return <Empty />;
          const d = objects(u19.data);
          return (
            <>
              <Funnel steps={steps} dropLabel={dropText(t)} />
              <p className="card-sub">
                {t("citizens.downloadedSub", { licences: n(sum(d, "licences")), citizens: n(sum(d, "citizens")) })}
              </p>
            </>
          );
        }}
      </Ready>
    </Card>
  );
}

function FormCard() {
  const { t } = useTranslation();
  const u07 = useFigure("U07");
  return (
    <Card question={t("citizens.formQ")} sub={t("citizens.formSub")} figures={["U07"]}>
      <Ready queries={[u07]}>
        {() => {
          const rows = objects(u07.data).sort((a, b) => Number(a.step_no) - Number(b.step_no));
          if (rows.length === 0) return <Empty />;
          return (
            <Funnel
              steps={rows.map((r) => ({ label: t("citizens.formStep", { n: r.step_no }), value: num(r.sessions) ?? 0 }))}
              dropLabel={dropText(t)}
            />
          );
        }}
      </Ready>
    </Card>
  );
}

function TimeCard() {
  const { t } = useTranslation();
  const u10 = useFigure("U10");
  return (
    <Card question={t("citizens.timeQ")} sub={t("citizens.timeSub")} figures={["U10"]}>
      <Ready queries={[u10]}>
        {() => {
          const r = objects(u10.data)[0];
          if (!r || !num(r.cases)) return <Empty />;
          return (
            <div className="stat-row">
              <Stat value={seconds(num(r.median_seconds))} label={t("goingLive.median")} />
              <Stat value={seconds(num(r.p90_seconds))} label={t("goingLive.p90")} />
            </div>
          );
        }}
      </Ready>
      <p className="card-sub">{t("citizens.timeTarget")}</p>
    </Card>
  );
}

/** A share over all accounts in view: a / (a + b), or a / b when b is already the total. */
function RateCard({ id, q, sub, a, b, ofTotal, target }: { id: string; q: string; sub: string; a: string; b: string; ofTotal?: boolean; target?: string }) {
  const { t } = useTranslation();
  const fig = useFigure(id);
  return (
    <Card question={t(`citizens.${q}`)} sub={t(`citizens.${sub}`)} figures={[id]}>
      <Ready queries={[fig]}>
        {() => {
          const rows = objects(fig.data);
          const x = sum(rows, a);
          const total = ofTotal ? sum(rows, b) : x + sum(rows, b);
          if (total === 0) return <Empty />;
          return (
            <p className="answer">
              {pct(x / total)} <small>{`${n(x)} / ${n(total)}`}</small>
            </p>
          );
        }}
      </Ready>
      {target && <p className="card-sub">{t(`citizens.${target}`)}</p>}
    </Card>
  );
}

function VerifyCard() {
  const { t } = useTranslation();
  const u12 = useFigure("U12");
  const u20 = useFigure("U20", "all");
  return (
    <Card question={t("citizens.verifyQ")} sub={t("citizens.verifySub")} figures={["U12", "U20"]}>
      <Ready queries={[u12, u20]}>
        {() => {
          const r = objects(u12.data)[0];
          const done = num(r?.completed) ?? 0;
          const failed = num(r?.failed) ?? 0;
          if (done + failed === 0) return <Empty />;
          return (
            <>
              <p className="answer">
                {pct(done / (done + failed))} <small>{`${n(done)} / ${n(done + failed)}`}</small>
              </p>
              <p className="card-sub">
                {t("citizens.verifyChecks", { started: n(sum(objects(u20.data), "checks_started")), results: n(sum(objects(u20.data), "results_shown")) })}
              </p>
            </>
          );
        }}
      </Ready>
    </Card>
  );
}
