import { useTranslation } from "react-i18next";
import { Building2, CircleCheck, FileCheck2, TriangleAlert, type LucideIcon } from "lucide-react";
import type { Account } from "../model/accounts";
import type { Licence } from "../model/licences";
import { n } from "../model/format";

/** Four numbers with their context underneath: what a reader checks before the list. */
export function AccountTiles({ accounts, licences }: { accounts: Account[]; licences: Map<string, Licence[]> }) {
  const { t } = useTranslation();
  const ids = new Set(accounts.map((a) => a.id));
  const mine = [...licences.entries()].filter(([id]) => ids.has(id)).flatMap(([, l]) => l);
  const live = accounts.filter((a) => a.status === "live").length;
  const stuck = accounts.filter((a) => a.status === "stalled");
  const inUse = mine.filter((l) => l.status === "live").length;
  const published = mine.filter((l) => l.status === "published").length;
  return (
    <div className="tiles">
      <Tile icon={Building2} label={t("board.tiles.accounts")} value={n(accounts.length)} sub={t("board.tiles.accountsSub", { licences: n(mine.length) })} />
      <Tile icon={CircleCheck} label={t("board.tiles.live")} value={n(live)} sub={t("board.tiles.liveSub", { total: n(accounts.length) })} />
      <Tile
        icon={TriangleAlert}
        label={t("board.tiles.stuck")}
        value={n(stuck.length)}
        tone={stuck.length ? "danger" : undefined}
        sub={stuck.length ? stuck.slice(0, 3).map((a) => a.id).join(" · ") + (stuck.length > 3 ? " …" : "") : t("board.tiles.stuckSubNone")}
      />
      <Tile
        icon={FileCheck2}
        label={t("board.tiles.licencesInUse")}
        value={n(inUse)}
        sub={t("board.tiles.licencesInUseSub", { total: n(mine.length), published: n(published) })}
      />
    </div>
  );
}

function Tile({ icon: Icon, label, value, sub, tone }: { icon: LucideIcon; label: string; value: string; sub: string; tone?: "danger" }) {
  return (
    <div className="tile">
      <span className="tile-head">
        <span className="tile-label">{label}</span>
        <span className={`tile-icon ${tone ? `tile-icon-${tone}` : ""}`} aria-hidden>
          <Icon size={18} />
        </span>
      </span>
      <span className={`tile-value ${tone ? `text-${tone}` : ""}`}>{value}</span>
      <span className="tile-sub">{sub}</span>
    </div>
  );
}
