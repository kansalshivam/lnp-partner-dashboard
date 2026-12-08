import { useTranslation } from "react-i18next";
import { useFigure } from "../api/hooks";
import { objects, time } from "../model/table";
import { ago, words } from "../model/format";

/**
 * Whether an instance is sending data (A08). Silence is not zero: when an instance is silent, the page says
 * its numbers may be incomplete instead of letting them read as "nothing happened".
 */
export function InstanceStatus({ instance }: { instance: string }) {
  const { t } = useTranslation();
  const a08 = useFigure("A08");
  const r = objects(a08.data).find((x) => x.instance_id === instance);
  if (!r) return null;
  const screensOnly = r.state === "screens only";
  const silent = r.state === "silent";
  const last = time(r.last_heartbeat);
  return (
    <>
      <p className="muted">
        {words(String(r.environment))} · {screensOnly ? t("dataHealth.screensOnly") : silent ? t("dataHealth.silent") : t("dataHealth.reporting")}
        {last && <> · {t("dataHealth.lastSignal", { when: ago(last) })}</>}
      </p>
      {screensOnly && (
        <p className="muted" role="note">
          {t("dataHealth.screensOnlyNote")}
        </p>
      )}
      {silent && (
        <p className="why quiet" role="note">
          {last ? t("instance.silentNote", { when: ago(last) }) : t("instance.silentNever")}
        </p>
      )}
    </>
  );
}
