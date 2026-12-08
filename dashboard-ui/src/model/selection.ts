import { useSyncExternalStore } from "react";
import type { Table } from "../api/client";
import { objects } from "./table";

/**
 * The partner and environment chosen at the top of every page. It is a viewer's convenience, kept in this browser only; the service still checks every instance against the
 * login, so a choice can only narrow what the login allows.
 */
export interface Selection {
  partner: string; // "all" or a partner id
  env: string; // "all" or an environment
}

export const ALL: Selection = { partner: "all", env: "all" };
const KEY = "dashboard-selection";
const listeners = new Set<() => void>();

function read(): Selection {
  try {
    const v = JSON.parse(localStorage.getItem(KEY) ?? "null") as Selection | null;
    if (v && typeof v.partner === "string" && typeof v.env === "string") return v;
  } catch {
    /* private mode or blocked storage: start with everything */
  }
  return ALL;
}

let current: Selection = read();

export function setSelection(s: Selection) {
  current = s;
  try {
    localStorage.setItem(KEY, JSON.stringify(s));
  } catch {
    /* kept for this page only */
  }
  listeners.forEach((l) => l());
}

export function useSelection(): Selection {
  return useSyncExternalStore(
    (cb) => {
      listeners.add(cb);
      return () => listeners.delete(cb);
    },
    () => current,
  );
}

/** One instance of eGov's instance list, as figure A08 returns it. */
export interface RegistryRow {
  instance: string;
  partner: string;
  environment: string;
}

export function registryRows(a08: Table | undefined): RegistryRow[] {
  return objects(a08)
    .map((r) => ({
      instance: String(r.instance_id),
      partner: r.partner_id == null ? String(r.instance_id) : String(r.partner_id),
      environment: String(r.environment),
    }))
    .filter((r) => r.instance && r.instance !== "null");
}

/** What a request carries for a choice: the instances it covers and, when one is chosen, the environment. */
export interface ScopeParams {
  instances: string[];
  environment?: string;
  key: string; // names the choice in caches
}

/** undefined: nothing chosen (everything the login allows). An empty instance list: the choice matches nothing. */
export function resolve(sel: Selection, rows: RegistryRow[]): ScopeParams | undefined {
  if (sel.partner === "all" && sel.env === "all") return undefined;
  const instances = rows
    .filter((r) => (sel.partner === "all" || r.partner === sel.partner) && (sel.env === "all" || r.environment === sel.env))
    .map((r) => r.instance)
    .sort();
  // A choice that still covers every instance (e.g. the only partner) narrows nothing: same answers as "all".
  const every = [...new Set(rows.map((r) => r.instance))];
  if (sel.env === "all" && instances.length === every.length && every.length > 0) return undefined;
  return { instances, environment: sel.env === "all" ? undefined : sel.env, key: `${sel.partner}@${sel.env}` };
}

/** The partners, and the environments available for the chosen partner (an environment it has no instance in is not offered). */
export function choices(rows: RegistryRow[], partner: string) {
  const partners = [...new Set(rows.map((r) => r.partner))].sort();
  const environments = [...new Set(rows.filter((r) => partner === "all" || r.partner === partner).map((r) => r.environment))].sort();
  return { partners, environments };
}
