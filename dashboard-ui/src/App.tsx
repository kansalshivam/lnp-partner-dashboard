import { lazy, Suspense, useEffect } from "react";
import { useTranslation } from "react-i18next";
import { Link, Navigate, Route, Routes, useLocation } from "react-router-dom";
import { useDetail, useMe } from "./api/hooks";
import { parseAccounts } from "./model/accounts";
import { Shell } from "./components/Shell";
import { ErrorState, Loading } from "./components/ui";
import { Overview } from "./screens/Overview";
import { Accounts } from "./screens/Accounts";
import { Instance } from "./screens/Instance";

// The pages people land on come in the first download; the rest load when first opened, so a low-end phone on a slow
// connection downloads and parses less before it can show anything.
const AccountDetail = lazy(() => import("./screens/AccountDetail").then((m) => ({ default: m.AccountDetail })));
const ServiceDetail = lazy(() => import("./screens/ServiceDetail").then((m) => ({ default: m.ServiceDetail })));
const GoingLive = lazy(() => import("./screens/GoingLive").then((m) => ({ default: m.GoingLive })));
const Usage = lazy(() => import("./screens/Usage").then((m) => ({ default: m.Usage })));
const Citizens = lazy(() => import("./screens/Citizens").then((m) => ({ default: m.Citizens })));
const Services = lazy(() => import("./screens/Services").then((m) => ({ default: m.Services })));
const DataHealth = lazy(() => import("./screens/DataHealth").then((m) => ({ default: m.DataHealth })));

function NotFound() {
  const { t } = useTranslation();
  return (
    <div className="page-head">
      <h1>{t("states.notFound")}</h1>
      <Link className="open-link" to="/">
        {t("states.backHome")}
      </Link>
    </div>
  );
}

/** Each page sets the browser title and moves focus to the content, so screen readers hear the new page. */
function useTitle() {
  const { t } = useTranslation();
  const { pathname } = useLocation();
  useEffect(() => {
    const key = pathname.split("/")[1] || "overview";
    const nav: Record<string, string> = {
      overview: "nav.overview",
      accounts: "nav.accounts",
      "going-live": "nav.goingLive",
      usage: "nav.usage",
      citizens: "nav.citizens",
      services: "nav.services",
      "data-health": "nav.dataHealth",
      instances: "nav.instance",
    };
    // An instance page is titled with the instance's name (eGov sees many; "Your instance" fits only a partner's menu).
    const instance = key === "instances" ? decodeURIComponent(pathname.split("/")[2] ?? "") : "";
    document.title = `${instance || (nav[key] ? t(nav[key]) : t("app.name"))} · ${t("app.name")}`;
    document.getElementById("content")?.focus({ preventScroll: true });
  }, [pathname, t]);
}

/** A partner lands on its instance; with several instances that have accounts, on the account list. */
function PartnerLanding() {
  const accounts = useDetail("accounts");
  if (accounts.isPending) return <Loading lines={3} />;
  const instances = [...new Set(parseAccounts(accounts.data).map((a) => a.instance))];
  return instances.length === 1 ? (
    <Navigate to={`/instances/${encodeURIComponent(instances[0])}`} replace />
  ) : (
    <Navigate to="/accounts" replace />
  );
}

export function App() {
  const me = useMe();
  useTitle();
  if (me.isError) {
    return (
      <main className="page">
        <ErrorState error={me.error} retry={() => void me.refetch()} />
      </main>
    );
  }
  if (!me.data) {
    return (
      <main className="page">
        <Loading lines={3} />
      </main>
    );
  }
  const egov = me.data.view === "egov";
  return (
    <Shell me={me.data}>
      <Suspense fallback={<Loading lines={3} />}>
      <Routes>
        {/* A partner lands on its own instance; with several instances, on the account list. */}
        <Route
          path="/"
          element={
            egov ? (
              <Overview />
            ) : (
              <PartnerLanding />
            )
          }
        />
        <Route path="/instances/:id" element={<Instance egov={egov} />} />
        <Route path="/accounts" element={<Accounts egov={egov} />} />
        <Route path="/accounts/:id" element={<AccountDetail />} />
        <Route path="/accounts/:id/services/:sid" element={<ServiceDetail />} />
        <Route path="/going-live" element={<GoingLive egov={egov} />} />
        <Route path="/usage" element={<Usage />} />
        <Route path="/citizens" element={<Citizens />} />
        <Route path="/services" element={<Services />} />
        {egov && <Route path="/data-health" element={<DataHealth />} />}
        <Route path="*" element={<NotFound />} />
      </Routes>
      </Suspense>
    </Shell>
  );
}
