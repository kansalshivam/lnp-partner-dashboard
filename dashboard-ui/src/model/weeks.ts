/** Monday of the week a day falls in (UTC), as yyyy-mm-dd. */
export function weekOf(day: string): string {
  const d = new Date(`${day.slice(0, 10)}T00:00:00Z`);
  const back = (d.getUTCDay() + 6) % 7;
  d.setUTCDate(d.getUTCDate() - back);
  return d.toISOString().slice(0, 10);
}

/** Every week from the first to the last, with zero for weeks without applications (gaps stay visible). */
export function weekly(rows: { day: string; applications: number }[]): { week: string; applications: number }[] {
  if (rows.length === 0) return [];
  const m = new Map<string, number>();
  for (const r of rows) m.set(weekOf(r.day), (m.get(weekOf(r.day)) ?? 0) + r.applications);
  const weeks = [...m.keys()].sort();
  const out: { week: string; applications: number }[] = [];
  for (let w = new Date(`${weeks[0]}T00:00:00Z`); w.toISOString().slice(0, 10) <= weeks[weeks.length - 1]; w.setUTCDate(w.getUTCDate() + 7)) {
    const k = w.toISOString().slice(0, 10);
    out.push({ week: k, applications: m.get(k) ?? 0 });
  }
  return out;
}
