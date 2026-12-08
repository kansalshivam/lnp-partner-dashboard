/**
 * The only way the pages get data: the dashboard service's API (same origin; the browser session is the Keycloak
 * login). The service applies the eGov / partner scope and holds the PostHog key; the pages never talk to PostHog.
 */

export type View = "egov" | "partner";

export interface Me {
  user: string;
  view: View;
  instances: string[];
  csrf?: { header: string; token: string };
}

export interface Settings {
  stallDays: number;
  dormantDays: number;
  targetBusinessDays: number;
  freshnessTargetMinutes: number;
  /** Where use counts when no environment is chosen (eGov's setting; production unless the instance is only UAT). */
  headlineEnvironment?: string;
  periods: Period[];
  defaultPeriod: Period;
}

export type Period = "7" | "30" | "90" | "all";
export type Cell = string | number | boolean | null;

export interface Table {
  id: string;
  title: string;
  columns: string[];
  rows: Cell[][];
  period?: Period;
  instances?: string[];
}

export class ApiError extends Error {
  constructor(public readonly status: number, message: string) {
    super(message);
  }
}

/** True only in preview.html, which shows made-up answers (sample.ts) and says so on every page. */
export const PREVIEW = import.meta.env.MODE === "preview";

/** Where the dashboard is hosted ("/" or e.g. "/partner-dashboard/"), from the page's <base href>. */
export const BASE_PATH = new URL(document.baseURI).pathname.replace(/\/?$/, "/");
const at = (path: string) => BASE_PATH + path.replace(/^\//, "");
const LOGIN = at("/oauth2/authorization/keycloak");

async function live<T>(path: string): Promise<T> {
  const r = await fetch(at(path), { credentials: "same-origin", headers: { Accept: "application/json" } });
  // Not logged in (or the session ended): the service answers with its login page or a 401.
  const html = (r.headers.get("content-type") ?? "").includes("text/html");
  if (r.status === 401 || (r.redirected && html) || (r.ok && html)) {
    window.location.assign(LOGIN);
    throw new ApiError(401, "login needed");
  }
  if (!r.ok) {
    let message = `HTTP ${r.status}`;
    try {
      message = ((await r.json()) as { error?: string }).error ?? message;
    } catch {
      /* not JSON */
    }
    throw new ApiError(r.status, message);
  }
  return (await r.json()) as T;
}

/** A page's partner / environment choice (model/selection.ts): the instances it covers and the chosen environment. */
export interface Scope {
  instances: string[];
  environment?: string;
  key: string;
}

/** The choice as query parameters; the service checks each instance against the login and the environment against its list. */
function scopeQuery(scope?: Scope): string {
  if (!scope) return "";
  const q = new URLSearchParams({ instances: scope.instances.join(",") });
  if (scope.environment) q.set("environment", scope.environment);
  return q.toString();
}

const service = {
  me: (): Promise<Me> => live("/v1/me"),
  settings: (): Promise<Settings> => live("/v1/settings"),
  figure: (id: string, period: Period = "30", scope?: Scope): Promise<Table> =>
    live(`/v1/figures/${id}?period=${period}${scope ? `&${scopeQuery(scope)}` : ""}`),
  detail: (id: "accounts" | "services" | "service_steps", account?: string, scope?: Scope): Promise<Table> => {
    const q = new URLSearchParams(scopeQuery(scope));
    if (account) q.set("account", account);
    const s = q.toString();
    return live(`/v1/details/${id}${s ? `?${s}` : ""}`);
  },
};

const preview: typeof service = {
  me: async () => (await import("./sample")).sample.me,
  settings: async () => (await import("./sample")).sample.settings,
  // A figure added after the sample was made shows as empty.
  figure: async (id, period = "30") =>
    (await import("./sample")).sample.figures[`${id}.${period}`] ?? { id, title: "", columns: [], rows: [] },
  detail: async (id, account) => {
    const t = (await import("./sample")).sample.lists[id];
    return account ? { ...t, rows: t.rows.filter((r) => r[t.columns.indexOf("account_id")] === account) } : t;
  },
};

export const api = PREVIEW ? preview : service;

/** Signing out ends the Keycloak session too (the service's logout). */
export function signOut(me: Me) {
  if (!me.csrf) return;
  const form = document.createElement("form");
  form.method = "post";
  form.action = at("/logout");
  const input = document.createElement("input");
  input.type = "hidden";
  input.name = "_csrf";
  input.value = me.csrf.token;
  form.appendChild(input);
  document.body.appendChild(form);
  form.submit();
}
