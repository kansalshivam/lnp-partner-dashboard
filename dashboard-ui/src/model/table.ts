import type { Cell, Table } from "../api/client";

export type Row = Record<string, Cell>;

/** A figure's rows as objects keyed by column name (the pages read columns by name, never by position). */
export function objects(t: Table | undefined): Row[] {
  if (!t) return [];
  return t.rows.map((r) => Object.fromEntries(t.columns.map((c, i) => [c, r[i] ?? null])));
}

/** The single value of a one-row figure (A06, S05, ...). */
export function single(t: Table | undefined, column: string): number | null {
  const r = objects(t)[0];
  return r ? num(r[column]) : null;
}

export function num(v: Cell | undefined): number | null {
  if (v === null || v === undefined || v === "") return null;
  const n = typeof v === "number" ? v : Number(v);
  return Number.isFinite(n) ? n : null;
}

export function bool(v: Cell | undefined): boolean {
  return v === true || v === 1 || v === "1" || v === "true";
}

/**
 * A time from PostHog, or null. LEFT JOINs without a match give 1970-01-01 instead of NULL (join_use_nulls = 0, as
 * in PostHog), so anything before 2000 is read as "none".
 */
export function time(v: Cell | undefined): Date | null {
  if (v === null || v === undefined || v === "") return null;
  const d = new Date(typeof v === "string" && !v.endsWith("Z") && !v.includes("+") ? v.replace(" ", "T") + "Z" : String(v));
  return Number.isNaN(d.getTime()) || d.getUTCFullYear() < 2000 ? null : d;
}

export function sum(rows: Row[], column: string): number {
  return rows.reduce((a, r) => a + (num(r[column]) ?? 0), 0);
}

export function groupSum(rows: Row[], key: string, value: string): Map<string, number> {
  const m = new Map<string, number>();
  for (const r of rows) {
    const k = String(r[key] ?? "");
    m.set(k, (m.get(k) ?? 0) + (num(r[value]) ?? 0));
  }
  return m;
}

export function median(values: number[]): number | null {
  if (values.length === 0) return null;
  const s = [...values].sort((a, b) => a - b);
  const m = Math.floor(s.length / 2);
  return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2;
}
