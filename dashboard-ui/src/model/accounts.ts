import type { Table } from "../api/client";
import { bool, num, objects, time } from "./table";

/** The six onboarding steps, as the figures count them (O01). Step 5 onwards = live (A06: at least one application). */
export const STEPS = [
  { n: 1, key: "created" },
  { n: 2, key: "confirmed" },
  { n: 3, key: "serviceAdded" },
  { n: 4, key: "published" },
  { n: 5, key: "firstApplication" },
  { n: 6, key: "firstCertificate" },
] as const;

export type StepKey = (typeof STEPS)[number]["key"];

/** Where an account is, in one word: what a reader acts on. */
export type Status = "stalled" | "settingUp" | "live" | "dormant" | "noRecord";

export interface Account {
  id: string;
  instance: string;
  country: string | null;
  step: number; // 0-6, 0 = no create event seen
  stepTimes: (Date | null)[]; // index 0..5 = steps 1..6
  lastStepAt: Date | null;
  daysAtStep: number | null; // only while not live
  lastApplicationAt: Date | null;
  daysSinceLastApplication: number | null;
  applications: number;
  certificates: number;
  stalled: boolean; // S01's rule, with eGov's stall setting
  dormant: boolean; // A13's rule, with eGov's dormant setting
  status: Status;
}

export function stepNumber(furthest: unknown): number {
  const n = parseInt(String(furthest ?? "0"), 10);
  return Number.isFinite(n) && n >= 0 && n <= 6 ? n : 0;
}

export function statusOf(a: Pick<Account, "step" | "stalled" | "dormant">): Status {
  if (a.step === 0) return "noRecord";
  if (a.dormant) return "dormant";
  if (a.step >= 5) return "live";
  if (a.stalled) return "stalled";
  return "settingUp";
}

/** The accounts detail list (same base views and settings as the figures). */
export function parseAccounts(t: Table | undefined): Account[] {
  return objects(t).map((r) => {
    const step = stepNumber(r.furthest_step);
    const a = {
      id: String(r.account_id),
      instance: String(r.instance_id ?? ""),
      country: r.country ? String(r.country) : null,
      step,
      stepTimes: [
        time(r.created_at),
        time(r.first_admin_at),
        time(r.first_template_added_at),
        time(r.first_published_at),
        time(r.first_application_at),
        time(r.first_certificate_at),
      ],
      lastStepAt: time(r.last_step_at),
      // No known step means no date to count from (PostHog then counts from 1970: "20,781 days").
      daysAtStep: step === 0 ? null : num(r.days_at_step),
      lastApplicationAt: time(r.last_application_at),
      daysSinceLastApplication: num(r.days_since_last_application),
      applications: num(r.applications) ?? 0,
      certificates: num(r.certificates) ?? 0,
      stalled: bool(r.stalled),
      dormant: bool(r.dormant),
    };
    return { ...a, status: statusOf(a) };
  });
}

/** Most urgent first: stalled longest, then dormant, then setting up, then live by activity. */
export function byUrgency(a: Account, b: Account): number {
  const rank: Record<Status, number> = { stalled: 0, dormant: 1, settingUp: 2, noRecord: 3, live: 4 };
  if (rank[a.status] !== rank[b.status]) return rank[a.status] - rank[b.status];
  if (a.status === "stalled" || a.status === "settingUp") return (b.daysAtStep ?? 0) - (a.daysAtStep ?? 0);
  if (a.status === "dormant") return (b.daysSinceLastApplication ?? 0) - (a.daysSinceLastApplication ?? 0);
  return b.applications - a.applications || a.id.localeCompare(b.id);
}

export function countBy<T extends string>(accounts: Account[], key: (a: Account) => T): Map<T, number> {
  const m = new Map<T, number>();
  for (const a of accounts) m.set(key(a), (m.get(key(a)) ?? 0) + 1);
  return m;
}

/** Instances in the order a reader expects: most accounts first. */
export function byInstance(accounts: Account[]): [string, Account[]][] {
  const m = new Map<string, Account[]>();
  for (const a of accounts) m.set(a.instance, [...(m.get(a.instance) ?? []), a]);
  return [...m.entries()].sort((x, y) => y[1].length - x[1].length || x[0].localeCompare(y[0]));
}

/** A service's name for people: its template's name, or its own code when it was built without a template. */
export function serviceName(s: { id: string; template: string | null }, words: (c: string) => string): string {
  return s.template && s.template !== s.id ? words(s.template) : s.id;
}

/** Admin set-up steps of a service, in the order of the admin configuration funnel (O13). */
export interface ServiceSteps {
  account: string;
  service: string;
  reached: Map<string, Date | null>;
}

export function parseServiceSteps(t: Table | undefined): ServiceSteps[] {
  const m = new Map<string, ServiceSteps>();
  for (const r of objects(t)) {
    const key = `${r.account_id}|${r.service_id}`;
    const s = m.get(key) ?? { account: String(r.account_id), service: String(r.service_id), reached: new Map() };
    s.reached.set(String(r.step), time(r.first_at));
    m.set(key, s);
  }
  return [...m.values()];
}

export interface Service {
  account: string;
  id: string;
  template: string | null;
  addedAt: Date | null;
  publishedAt: Date | null;
  applications: number;
  certificates: number;
  lastApplicationAt: Date | null;
}

export function parseServices(t: Table | undefined): Service[] {
  return objects(t).map((r) => ({
    account: String(r.account_id),
    id: String(r.service_id),
    template: r.template_type ? String(r.template_type) : null,
    addedAt: time(r.added_at),
    publishedAt: time(r.published_at),
    applications: num(r.applications) ?? 0,
    certificates: num(r.certificates) ?? 0,
    lastApplicationAt: time(r.last_application_at),
  }));
}

/**
 * The set-up steps the admin console makes an admin finish in order: it does not let anyone move on before the
 * template, categories and form are confirmed and then the workflow. A later step therefore proves these
 * were done, even when their screen events never reached PostHog.
 */
export const ORDERED_STEPS = ["Template added", "Categories configured", "Form configured", "Workflow configured"];

/** Steps proven by a later step, though no event of their own arrived ("done, no record"). */
export function inferredSteps(order: string[], s: ServiceSteps): Set<string> {
  const steps = order.filter((x) => x !== "Template viewed");
  const furthest = steps.reduce((m, step, i) => (s.reached.has(step) ? i : m), -1);
  return new Set(steps.filter((step, i) => i < furthest && ORDERED_STEPS.includes(step) && !s.reached.has(step)));
}

/** The next admin step a service has not reached (counting steps a later one proves), in funnel order; null when published. */
export function nextStep(order: string[], s: ServiceSteps): string | null {
  if (s.reached.has("Service published")) return null;
  const proven = inferredSteps(order, s);
  return order.find((step) => step !== "Template viewed" && !s.reached.has(step) && !proven.has(step)) ?? null;
}
