import { useEffect, useState, type ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { NavLink, useLocation } from "react-router-dom";
import { Building2, Flag, HeartPulse, Inbox, Layers, LayoutDashboard, LogOut, Menu, Network, Route, X } from "lucide-react";
import { PREVIEW, signOut, type Me } from "../api/client";
import { useDetail, useFigure } from "../api/hooks";
import { parseAccounts } from "../model/accounts";
import { objects, time } from "../model/table";
import { ago } from "../model/format";
import { ScopeBar } from "./ScopeBar";
import logo from "../assets/egov-foundation.png";

// The drill-down first (overview › instance › account › licence); the platform-wide summaries after, smaller.
const MAIN = [
  { to: "/", key: "overview", icon: LayoutDashboard, egovOnly: true },
  { to: "/accounts", key: "accounts", icon: Building2, egovOnly: false },
  { to: "/data-health", key: "dataHealth", icon: HeartPulse, egovOnly: true },
] as const;
const SUMMARIES = [
  { to: "/going-live", key: "goingLive", icon: Flag },
  { to: "/usage", key: "usage", icon: Inbox },
  { to: "/citizens", key: "citizens", icon: Route },
  { to: "/services", key: "services", icon: Layers },
] as const;

/** The newest data received from any instance in view (H06), so every page says how current it is. */
function DataAsOf() {
  const { t } = useTranslation();
  const h06 = useFigure("H06");
  const latest = objects(h06.data)
    .map((r) => time(r.last_received))
    .filter((d): d is Date => d !== null)
    .sort((a, b) => b.getTime() - a.getTime())[0];
  if (!latest) return null;
  return (
    <span className="muted" style={{ fontSize: "var(--text-sm)" }} title={latest.toISOString()}>
      {t("app.dataAsOf", { when: ago(latest) })}
    </span>
  );
}

export function Shell({ me, children }: { me: Me; children: ReactNode }) {
  const { t } = useTranslation();
  const [open, setOpen] = useState(false);
  const location = useLocation();
  useEffect(() => setOpen(false), [location.pathname]);
  useEffect(() => {
    if (!open) return;
    const esc = (e: KeyboardEvent) => e.key === "Escape" && setOpen(false);
    document.addEventListener("keydown", esc);
    return () => document.removeEventListener("keydown", esc);
  }, [open]);
  const accounts = useDetail("accounts");
  // Only instances with accounts get a page in the menu.
  const withAccounts = new Set(parseAccounts(accounts.data).map((a) => a.instance));
  const own = me.view === "partner" ? me.instances.filter((i) => withAccounts.has(i)) : [];
  // A partner with one instance: its instance page is its account list, so "Accounts" would show the same page twice.
  const items = MAIN.filter((i) => (!i.egovOnly || me.view === "egov") && !(i.key === "accounts" && me.view === "partner" && own.length === 1));
  return (
    <div className="shell">
      <a
        className="skip"
        href="#content"
        onClick={(e) => {
          e.preventDefault(); // with a <base href>, "#content" would open the first page
          document.getElementById("content")?.focus();
        }}
      >
        {t("app.skip")}
      </a>
      <nav className="nav" data-open={open} aria-label={t("app.name")}>
        <NavLink to="/" className="brand">
          <img className="brand-logo" src={logo} alt={t("app.org")} width={95} height={36} />
          <span>
            <span className="brand-name">{t("app.name")}</span>
            <br />
            <span className="brand-sub">{t("app.byline")}</span>
          </span>
        </NavLink>
        <ul>
          {own.map((i) => (
            <li key={i}>
              <NavLink to={`/instances/${encodeURIComponent(i)}`} className="nav-link">
                <Network size={18} aria-hidden />
                {own.length === 1 ? t("nav.instance") : i}
              </NavLink>
            </li>
          ))}
          {items.map(({ to, key, icon: Icon }) => (
            <li key={key}>
              <NavLink to={to} end={to === "/" || to === "/accounts"} className="nav-link">
                <Icon size={18} aria-hidden />
                {t(`nav.${key}`)}
              </NavLink>
            </li>
          ))}
        </ul>
        <div className="nav-group">
          <span className="nav-group-label">{t("nav.summaries")}</span>
          <ul>
            {SUMMARIES.map(({ to, key, icon: Icon }) => (
              <li key={key}>
                <NavLink to={to} className="nav-link nav-link-small">
                  <Icon size={16} aria-hidden />
                  {t(`nav.${key}`)}
                </NavLink>
              </li>
            ))}
          </ul>
        </div>
        <div className="nav-foot">
          <DataAsOf />
        </div>
      </nav>
      <div className="main">
        {PREVIEW && (
          <div className="banner" role="note">
            {t("app.sample")}
          </div>
        )}
        <header className="topbar">
          <button
            type="button"
            className="icon-button menu-button"
            aria-label={open ? t("how.close") : t("app.name")}
            aria-expanded={open}
            onClick={() => setOpen((o) => !o)}
          >
            {open ? <X size={20} aria-hidden /> : <Menu size={20} aria-hidden />}
          </button>
          <span className="topbar-title">{me.view === "egov" ? t("app.viewEgov") : t("app.viewPartner")}</span>
          <div className="user">
            <span className="avatar" aria-hidden>
              {(me.user || "?").slice(0, 1).toUpperCase()}
            </span>
            <span className="user-text">
              <span className="user-name">{me.user}</span>
              <span className="user-scope">{me.view === "egov" ? t("app.scopeEgov") : me.instances.join(", ")}</span>
            </span>
            {!PREVIEW && (
              <button type="button" className="button button-quiet sign-out" onClick={() => signOut(me)}>
                <LogOut size={16} aria-hidden />
                {t("app.signOut")}
              </button>
            )}
          </div>
        </header>
        <main id="content" className="page" tabIndex={-1}>
          <ScopeBar egov={me.view === "egov"} />
          {children}
        </main>
      </div>
    </div>
  );
}
