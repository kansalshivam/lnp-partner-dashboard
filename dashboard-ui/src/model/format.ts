import i18n from "../i18n";

const lang = () => i18n.language || "en";

export function n(v: number | null | undefined, digits = 0): string {
  if (v === null || v === undefined || !Number.isFinite(v)) return "—";
  return new Intl.NumberFormat(lang(), { maximumFractionDigits: digits }).format(v);
}

/** A share from 0..1 as a whole percent ("47%"); one decimal under 10% so small shares don't read as 0. */
export function pct(share: number | null | undefined): string {
  if (share === null || share === undefined || !Number.isFinite(share)) return "—";
  const p = share * 100;
  return `${new Intl.NumberFormat(lang(), { maximumFractionDigits: p > 0 && p < 10 ? 1 : 0 }).format(p)}%`;
}

export function date(d: Date | null | undefined): string {
  if (!d) return "—";
  return new Intl.DateTimeFormat(lang(), { day: "numeric", month: "short", year: "numeric" }).format(d);
}

/** "today", "3 days ago", "5 weeks ago": how long since, in words. */
export function ago(d: Date | null | undefined, now = new Date()): string {
  if (!d) return "—";
  const days = Math.floor((now.getTime() - d.getTime()) / 86_400_000);
  const rtf = new Intl.RelativeTimeFormat(lang(), { numeric: "auto" });
  if (days < 1) return rtf.format(0, "day");
  if (days < 14) return rtf.format(-days, "day");
  if (days < 70) return rtf.format(-Math.round(days / 7), "week");
  return rtf.format(-Math.round(days / 30), "month");
}

export function minutesAsWords(min: number | null | undefined): string {
  if (min === null || min === undefined) return "—";
  if (min < 60) return i18n.t("units.minutes", { count: Math.round(min) });
  if (min < 48 * 60) return i18n.t("units.hours", { count: Math.round(min / 60) });
  return i18n.t("units.days", { count: Math.round(min / 1440) });
}

export function seconds(s: number | null | undefined): string {
  if (s === null || s === undefined) return "—";
  if (s < 90) return i18n.t("units.seconds", { count: Math.round(s) });
  return i18n.t("units.minutes", { count: Math.round(s / 60) });
}

/** Codes from the product (FIRE_NOC, payment_setup_pending) in plain words when no translation exists. */
export function words(code: string | null | undefined): string {
  if (!code) return "—";
  const key = `codes.${code}`;
  if (i18n.exists(key)) return i18n.t(key);
  const s = code.replace(/[_-]+/g, " ").toLowerCase().trim();
  return s.charAt(0).toUpperCase() + s.slice(1);
}

/** eGov's headline environment in a sentence: "production", or the environment's name (e.g. "Test (UAT)"). */
export function headlineWords(env: string | null | undefined): string {
  return !env || env === "production" ? i18n.t("scope.productionWord") : words(env);
}

/** A day count for the text: one decimal at most (a median can be 18.000000000000007), 0 when missing. */
export function round1(v: number | null | undefined): number {
  return v == null || !Number.isFinite(v) ? 0 : Math.round(v * 10) / 10;
}
