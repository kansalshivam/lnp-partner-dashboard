import { inferredSteps, nextStep, serviceName, type Service, type ServiceSteps } from "./accounts";

/**
 * One licence (service) of an account as the account board shows it: its admin set-up steps in the funnel's order
 * (O13), when each was reached and how long it took after the one before, where it waits and for how long.
 */
export type LicenceStatus = "live" | "published" | "settingUp" | "stalled";

export interface LicenceStep {
  step: string;
  reached: boolean;
  inferred: boolean; // done, proven by a later step, but no event of its own arrived
  at: Date | null;
  took: number | null; // whole days since the previous reached step (or since the licence was added)
  here: boolean; // the step it waits at
}

export interface Licence {
  account: string;
  id: string;
  name: string;
  steps: LicenceStep[];
  done: number;
  waiting: string | null;
  daysWaiting: number | null; // only while not published
  applications: number;
  certificates: number;
  lastApplicationAt: Date | null;
  publishedAt: Date | null;
  status: LicenceStatus;
}

const DAY = 86_400_000;
const days = (from: Date, to: Date) => Math.max(0, Math.floor((to.getTime() - from.getTime()) / DAY));

/**
 * A licence's status in one word. "Stuck" uses eGov's stall setting (the same number S01 uses for accounts), applied
 * to the days at the step it waits at; no other threshold is added.
 */
export function licenceStatus(l: Pick<Licence, "applications" | "publishedAt" | "daysWaiting">, stallDays: number): LicenceStatus {
  if (l.applications > 0) return "live";
  if (l.publishedAt) return "published";
  if (l.daysWaiting !== null && l.daysWaiting > stallDays) return "stalled";
  return "settingUp";
}

export function toLicence(s: Service, st: ServiceSteps | undefined, order: string[], stallDays: number, now: Date, words: (c: string) => string): Licence {
  const published = s.publishedAt ?? (st?.reached.get("Service published") || null);
  // A licence receiving applications is in use even when its publishing came before data collection: it waits nowhere.
  const settled = published !== null || s.applications > 0;
  const waiting = settled ? null : st ? nextStep(["Template viewed", ...order], st) : (order[0] ?? null);
  const proven = st ? inferredSteps(order, st) : new Set<string>();
  let prev: Date | null = s.addedAt;
  const steps = order.map((step) => {
    const inferred = proven.has(step);
    const reached = (st?.reached.has(step) ?? false) || inferred;
    const at = st?.reached.get(step) ?? null;
    const took = reached && at && prev ? days(prev, at) : null;
    if (reached && at) prev = at;
    return { step, reached, inferred, at, took, here: step === waiting };
  });
  const last = [s.addedAt, ...steps.map((x) => x.at)].filter((d): d is Date => d !== null).sort((a, b) => b.getTime() - a.getTime())[0];
  const daysWaiting = settled ? null : last ? days(last, now) : null;
  const base = {
    account: s.account,
    id: s.id,
    name: serviceName(s, words),
    steps,
    done: steps.filter((x) => x.reached).length,
    waiting,
    daysWaiting,
    applications: s.applications,
    certificates: s.certificates,
    lastApplicationAt: s.lastApplicationAt,
    publishedAt: published,
  };
  return { ...base, status: licenceStatus(base, stallDays) };
}

/** The licences of each account, most urgent first: stuck longest, then setting up, then published, then in use. */
export function licencesByAccount(
  services: Service[],
  steps: ServiceSteps[],
  order: string[],
  stallDays: number,
  now: Date,
  words: (c: string) => string,
): Map<string, Licence[]> {
  const reached = new Map(steps.map((s) => [`${s.account}|${s.service}`, s]));
  const rank: Record<LicenceStatus, number> = { stalled: 0, settingUp: 1, published: 2, live: 3 };
  const m = new Map<string, Licence[]>();
  for (const s of services) {
    const l = toLicence(s, reached.get(`${s.account}|${s.id}`), order, stallDays, now, words);
    m.set(s.account, [...(m.get(s.account) ?? []), l]);
  }
  for (const list of m.values()) {
    list.sort((a, b) => rank[a.status] - rank[b.status] || (b.daysWaiting ?? 0) - (a.daysWaiting ?? 0) || b.applications - a.applications || a.id.localeCompare(b.id));
  }
  return m;
}
