import { useEffect, useRef, useState } from "react";
import { date, n } from "../model/format";

/**
 * Applications per week as columns; every week shown, empty ones too, so gaps are visible. The columns share out the
 * width of the card they sit in (measured, not scaled, so the labels keep their size).
 */
export function WeeklyColumns({ weeks, label, height = 160 }: { weeks: { week: string; applications: number }[]; label: string; height?: number }) {
  const ref = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(0);
  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    const ro = new ResizeObserver(([e]) => setWidth(Math.floor(e.contentRect.width)));
    ro.observe(el);
    return () => ro.disconnect();
  }, []);
  const top = Math.max(1, ...weeks.map((w) => w.applications));
  const H = height;
  const gap = 6;
  // Columns share out the card's width (8px at the narrowest, 120px at the widest).
  const bw = Math.max(8, Math.min(120, ((width || 720) - gap * weeks.length) / Math.max(1, weeks.length)));
  const W = weeks.length * (bw + gap);
  const day = (w: string) => new Date(`${w}T00:00:00Z`);
  // A label needs ~64px: label every k-th week so labels never touch, and always the first.
  const every = Math.max(1, Math.ceil(64 / (bw + gap)));
  const tick = (i: number) => i % every === 0;
  return (
    <div ref={ref} style={{ overflowX: "auto" }}>
      <svg width={W} height={H + 24} role="img" aria-label={label} style={{ display: "block" }}>
        {weeks.map((w, i) => {
          const h = (w.applications / top) * H;
          return (
            <g key={w.week}>
              <rect x={i * (bw + gap)} y={H - h} width={bw} height={Math.max(h, w.applications ? 2 : 0)} rx={3} fill="var(--primary)">
                <title>{`${date(day(w.week))}: ${n(w.applications)}`}</title>
              </rect>
              {tick(i) && (
                <text x={i * (bw + gap)} y={H + 16} fontSize="12" fill="var(--text-muted)">
                  {new Intl.DateTimeFormat(undefined, { day: "numeric", month: "short" }).format(day(w.week))}
                </text>
              )}
            </g>
          );
        })}
        <line x1={0} x2={W} y1={H} y2={H} stroke="var(--border)" />
      </svg>
    </div>
  );
}
