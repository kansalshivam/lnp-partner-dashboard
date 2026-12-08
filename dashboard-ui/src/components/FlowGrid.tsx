import { Children, useEffect, useRef, type ReactNode } from "react";

/** One grid row unit, in px; a card spans as many units as its height needs. */
const UNIT = 4;
const GAP = 16;

/**
 * Two-column card area where each card keeps its own height and goes to whichever column is shorter at that point:
 * cards read left to right, top to bottom; no card is stretched (no empty box) and no slot is left empty (no gap);
 * both columns end close to level. A card's span is re-measured whenever its content changes (data arriving, a list
 * opening). One column on narrow screens (the grid's own columns rule).
 */
export function FlowGrid({ children }: { children: ReactNode }) {
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const grid = ref.current;
    if (!grid) return;
    const fit = (el: HTMLElement) => {
      // The card's own height plus one gap, in row units.
      el.style.gridRowEnd = `span ${Math.max(1, Math.ceil((el.getBoundingClientRect().height + GAP) / UNIT))}`;
    };
    const ro = new ResizeObserver((entries) => entries.forEach((e) => fit(e.target as HTMLElement)));
    const watch = () => [...grid.children].forEach((c) => ro.observe(c));
    watch();
    const mo = new MutationObserver(watch);
    mo.observe(grid, { childList: true });
    return () => {
      ro.disconnect();
      mo.disconnect();
    };
  }, []);
  return (
    <div ref={ref} className="flow-grid">
      {Children.toArray(children)}
    </div>
  );
}
