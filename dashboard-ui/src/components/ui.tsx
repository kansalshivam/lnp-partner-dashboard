import { useEffect, useId, useRef, useState, type ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router-dom";
import { ArrowRight, Info } from "lucide-react";
import type { UseQueryResult } from "@tanstack/react-query";
import { ApiError, type Period } from "../api/client";
import { useSettings } from "../api/hooks";
import type { Status } from "../model/accounts";
import { headlineWords, n } from "../model/format";

/** "How is this counted?" for one or more figures: the method stays behind this button, never on the page. */
export function HowCounted({ figures }: { figures: string[] }) {
  const { t } = useTranslation();
  const settings = useSettings().data;
  const [open, setOpen] = useState(false);
  const id = useId();
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!open) return;
    const close = (e: Event) => {
      if (e instanceof KeyboardEvent ? e.key === "Escape" : !ref.current?.contains(e.target as Node)) setOpen(false);
    };
    document.addEventListener("keydown", close);
    document.addEventListener("mousedown", close);
    return () => {
      document.removeEventListener("keydown", close);
      document.removeEventListener("mousedown", close);
    };
  }, [open]);
  return (
    <div className="how" ref={ref}>
      <button
        type="button"
        className="icon-button"
        aria-expanded={open}
        aria-controls={id}
        aria-label={t("how.button")}
        title={t("how.button")}
        onClick={() => setOpen((o) => !o)}
      >
        <Info size={18} aria-hidden />
      </button>
      {open && (
        <div className="how-panel" id={id} role="dialog" aria-label={t("how.button")}>
          {figures.map((f) => (
            <div key={f} className="how-item">
              <p>{t(`figure.${f}`, { ...settings, env: headlineWords(settings?.headlineEnvironment) })}</p>
              <p className="how-from">
                <span>{t("how.from")}</span> {t(`source.${f}`, { env: headlineWords(settings?.headlineEnvironment) })}
              </p>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}

/** A card that answers one question. The answer leads; the method is behind the info button. */
export function Card({
  question,
  figures,
  children,
  sub,
  action,
  to,
}: {
  question: string;
  figures?: string[];
  children: ReactNode;
  sub?: ReactNode;
  action?: ReactNode;
  to?: string;
}) {
  const { t } = useTranslation();
  return (
    <section className="card" aria-label={question}>
      <div className="card-head">
        <h2>{question}</h2>
        <div style={{ display: "flex", gap: 4, alignItems: "center" }}>
          {action}
          {figures && figures.length > 0 && <HowCounted figures={figures} />}
        </div>
      </div>
      {sub && <p className="card-sub">{sub}</p>}
      {children}
      {to && (
        <Link className="open-link" to={to}>
          {t("overview.open")} <ArrowRight size={16} aria-hidden />
        </Link>
      )}
    </section>
  );
}

export function StatusChip({ status }: { status: Status }) {
  const { t } = useTranslation();
  return (
    <span className={`chip chip-${status}`}>
      <span className="chip-dot" aria-hidden />
      {t(`status.${status}`)}
    </span>
  );
}

/** Six onboarding steps as a compact track; the step an account is stuck at is red. */
export function Track({ step, stuck }: { step: number; stuck: boolean }) {
  const { t } = useTranslation();
  return (
    <span className="track" role="img" aria-label={`${step} / 6 · ${t(`steps.${step}`)}`}>
      {[1, 2, 3, 4, 5, 6].map((s) => (
        <span key={s} className={s < step ? "done" : s === step ? (stuck ? "stuck" : "done") : ""} />
      ))}
    </span>
  );
}

export type CountUnit = "accounts" | "services" | "applications" | "certificates" | "payments" | "issues";

export interface Bar {
  label: string;
  value: number;
  display?: string;
  tone?: "brand" | "danger";
  to?: string;
}

/** Sorted horizontal bars: the default for comparing a few amounts (length is read most accurately). */
/** `unit` names what each bar counts ("accounts", "services"…), so every number is read with its unit. */
export function BarList({ bars, max, label, unit }: { bars: Bar[]; max?: number; label: string; unit?: CountUnit }) {
  const { t } = useTranslation();
  const top = max ?? Math.max(1, ...bars.map((b) => b.value));
  return (
    <ul className="bars" aria-label={label}>
      {bars.map((b) => (
        <li key={b.label} className="bar-row">
          <span className="bar-label">{b.to ? <Link to={b.to}>{b.label}</Link> : b.label}</span>
          <span className="bar-track" aria-hidden>
            <span
              className={`bar-fill ${b.tone ?? ""}`}
              style={{ display: "block", width: `${Math.max(0, Math.min(100, (b.value / top) * 100))}%` }}
            />
          </span>
          <span className="bar-value">{b.display ?? (unit ? t(`units.${unit}`, { count: b.value, formatted: n(b.value) }) : n(b.value))}</span>
        </li>
      ))}
    </ul>
  );
}

/** Steps in order, with the loss between each pair written out; the biggest loss is marked. */
export function Funnel({ steps, dropLabel }: { steps: { label: string; value: number }[]; dropLabel: (lost: number, share: number) => string }) {
  const top = Math.max(1, ...steps.map((s) => s.value));
  const drops = steps.slice(1).map((s, i) => steps[i].value - s.value);
  const worst = Math.max(...drops, 0);
  return (
    <ol className="funnel">
      {steps.map((s, i) => (
        <li key={s.label}>
          <div className="bar-row">
            <span className="bar-label">{s.label}</span>
            <span className="bar-track" aria-hidden>
              <span className="bar-fill" style={{ display: "block", width: `${(s.value / top) * 100}%` }} />
            </span>
            <span className="bar-value">{n(s.value)}</span>
          </div>
          {i < steps.length - 1 && drops[i] > 0 && (
            <div className={`funnel-drop ${drops[i] === worst ? "big" : ""}`}>
              {dropLabel(drops[i], s.value ? drops[i] / s.value : 0)}
            </div>
          )}
        </li>
      ))}
    </ol>
  );
}

/** A share as one bar: how much of the whole is done, with the counts written beside it. */
export function Meter({ value, max, label }: { value: number; max: number; label: string }) {
  const share = max > 0 ? Math.max(0, Math.min(1, value / max)) : 0;
  return (
    <div className="meter">
      <span className="bar-track meter-track" role="meter" aria-valuemin={0} aria-valuemax={max} aria-valuenow={value} aria-label={label}>
        <span className="bar-fill" style={{ display: "block", width: `${share * 100}%` }} />
      </span>
      <span className="meter-label">{label}</span>
    </div>
  );
}

export function Stat({ value, label }: { value: ReactNode; label: ReactNode }) {
  return (
    <div className="stat">
      <span className="stat-value">{value}</span>
      <span className="stat-label">{label}</span>
    </div>
  );
}

export function PeriodSwitch({ value, onChange }: { value: Period; onChange: (p: Period) => void }) {
  const { t } = useTranslation();
  const periods: Period[] = ["7", "30", "90", "all"];
  const id = useId();
  return (
    <>
      <label htmlFor={id} className="visually-hidden">
        {t("period.label")}
      </label>
      <select id={id} className="select" value={value} onChange={(e) => onChange(e.target.value as Period)}>
        {periods.map((p) => (
          <option key={p} value={p}>
            {t(`period.${p}`)}
          </option>
        ))}
      </select>
    </>
  );
}

export function Loading({ lines = 2 }: { lines?: number }) {
  const { t } = useTranslation();
  return (
    <div role="status" aria-label={t("states.loading")} style={{ display: "grid", gap: 8 }}>
      {Array.from({ length: lines }, (_, i) => (
        <div key={i} className="skeleton" style={{ width: `${90 - i * 25}%`, height: i === 0 ? 28 : 14 }} />
      ))}
    </div>
  );
}

export function ErrorState({ error, retry }: { error: unknown; retry?: () => void }) {
  const { t } = useTranslation();
  if (error instanceof ApiError && error.status === 403) return <p className="state">{t("states.forbidden")}</p>;
  return (
    <div className="state state-error" role="alert">
      <span>{t("states.error")}</span>
      <span className="muted">{t("states.errorDetail")}</span>
      {retry && (
        <button type="button" className="button" onClick={retry}>
          {t("states.retry")}
        </button>
      )}
    </div>
  );
}

export function Empty({ children }: { children?: ReactNode }) {
  const { t } = useTranslation();
  return <p className="state">{children ?? t("states.noData")}</p>;
}

/**
 * Renders a card's body once every query it needs has answered; a failing query shows an error in this card only,
 * never blanking the page.
 */
export function Ready({
  queries,
  lines,
  children,
}: {
  queries: UseQueryResult<unknown, unknown>[];
  lines?: number;
  children: () => ReactNode;
}) {
  const failed = queries.find((q) => q.isError);
  if (failed) return <ErrorState error={failed.error} retry={() => queries.forEach((q) => q.isError && void q.refetch())} />;
  if (queries.some((q) => q.isPending)) return <Loading lines={lines} />;
  return <>{children()}</>;
}
