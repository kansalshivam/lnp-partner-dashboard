import type { Account } from "./accounts";
import type { Row } from "./table";
import { num } from "./table";

/**
 * People counts under five are shown as "<5": a count of 1 or 2 staff points at a person.
 * Zero stays 0 (nobody), unknown stays "—".
 */
export function people(count: number | null | undefined, format: (n: number) => string = String): string {
  if (count === null || count === undefined) return "—";
  if (count > 0 && count < 5) return "<5";
  return format(count);
}

/** Rows of an account-level figure that belong to these accounts (a figure has no instance column of its own). */
export function forAccounts(rows: Row[], accounts: Account[]): Row[] {
  const ids = new Set(accounts.map((a) => a.id));
  return rows.filter((r) => ids.has(String(r.account_id)));
}

export function sumFor(rows: Row[], accounts: Account[], column: string): number {
  return forAccounts(rows, accounts).reduce((s, r) => s + (num(r[column]) ?? 0), 0);
}

/** One instance's summary, from the accounts list (same rules as the figures: S01, A13, live = step 5 or 6). */
export interface InstanceSummary {
  instance: string;
  accounts: number;
  live: number;
  stalled: number;
  dormant: number;
  settingUp: number;
}

export function summarise(instance: string, accounts: Account[]): InstanceSummary {
  const mine = accounts.filter((a) => a.instance === instance);
  return {
    instance,
    accounts: mine.length,
    live: mine.filter((a) => a.status === "live").length,
    stalled: mine.filter((a) => a.status === "stalled").length,
    dormant: mine.filter((a) => a.status === "dormant").length,
    settingUp: mine.filter((a) => a.status === "settingUp").length,
  };
}
