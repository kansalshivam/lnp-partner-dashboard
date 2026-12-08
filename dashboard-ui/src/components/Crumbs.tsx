import { Fragment } from "react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router-dom";
import { ChevronRight } from "lucide-react";

/** Where you are in the drill-down: overview › instance › account › licence. The last item is the current page. */
export function Crumbs({ items }: { items: { label: string; to?: string }[] }) {
  const { t } = useTranslation();
  return (
    <nav aria-label={t("crumbs.label")} className="crumbs">
      <ol>
        {items.map((it, i) => (
          <Fragment key={`${it.label}-${i}`}>
            <li>
              {it.to && i < items.length - 1 ? (
                <Link to={it.to}>{it.label}</Link>
              ) : (
                <span aria-current="page">{it.label}</span>
              )}
            </li>
            {i < items.length - 1 && (
              <li aria-hidden className="crumb-sep">
                <ChevronRight size={14} />
              </li>
            )}
          </Fragment>
        ))}
      </ol>
    </nav>
  );
}
