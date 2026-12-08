import { describe, expect, it } from "vitest";
import { readFileSync, readdirSync, statSync } from "node:fs";
import { join } from "node:path";
import { sample } from "../api/sample";
import { parseServiceSteps, parseServices, type Service } from "./accounts";
import { licenceStatus, licencesByAccount, toLicence } from "./licences";
import { objects } from "./table";

const ORDER = ["Template added", "Categories", "Form", "Workflow", "Service published"];
const d = (s: string) => new Date(`${s}T00:00:00Z`);
const NOW = d("2026-10-31");
const same = (c: string) => c;
const svc = (over: Partial<Service> = {}): Service => ({
  account: "A1",
  id: "S1",
  template: null,
  addedAt: d("2026-09-01"),
  publishedAt: null,
  applications: 0,
  certificates: 0,
  lastApplicationAt: null,
  ...over,
});

describe("licences", () => {
  it("counts earlier set-up steps as done when a later one is reached", () => {
    const FUNNEL = ["Template added", "Categories configured", "Form configured", "Workflow configured", "Checklist configured",
      "Go live checklist started", "Go live checklist completed", "Service published"];
    // The workflow, checklist and go-live checklist arrived on 31 Aug; template, categories and form never did.
    const reached = new Map([["Workflow configured", d("2026-08-31")], ["Checklist configured", d("2026-08-31")],
      ["Go live checklist started", d("2026-08-31")], ["Go live checklist completed", d("2026-08-31")]]);
    const l = toLicence(svc({ addedAt: d("2026-08-31") }), { account: "A1", service: "BUSINESS_LICENSE", reached }, FUNNEL, 10, NOW, same);
    expect(l.waiting).toBe("Service published");
    expect(l.steps.slice(0, 3).map((s) => [s.reached, s.inferred, s.at])).toEqual([[true, true, null], [true, true, null], [true, true, null]]);
    expect(l.steps[7].reached).toBe(false);
    expect(l.done).toBe(7);
    expect(l.status).toBe("stalled");
  });

  it("never infers steps after the workflow, and never before any later step", () => {
    const FUNNEL = ["Template added", "Categories configured", "Form configured", "Workflow configured", "Checklist configured", "Service published"];
    const reached = new Map([["Template added", d("2026-10-01")]]);
    const l = toLicence(svc(), { account: "A1", service: "S1", reached }, FUNNEL, 10, NOW, same);
    expect(l.steps.filter((s) => s.inferred)).toEqual([]);
    expect(l.waiting).toBe("Categories configured");
  });

  it("knows where a licence waits, how long, and how long each step took", () => {
    const steps = { account: "A1", service: "S1", reached: new Map([["Template added", d("2026-09-01")], ["Categories", d("2026-09-04")]]) };
    const l = toLicence(svc(), steps, ORDER, 10, NOW, same);
    expect(l.waiting).toBe("Form");
    expect(l.daysWaiting).toBe(57);
    expect(l.steps.map((s) => s.took)).toEqual([0, 3, null, null, null]);
    expect(l.steps.find((s) => s.here)?.step).toBe("Form");
    expect(l.done).toBe(2);
    expect(l.status).toBe("stalled");
  });

  it("uses only eGov's stall setting for 'stuck'", () => {
    expect(licenceStatus({ applications: 0, publishedAt: null, daysWaiting: 10 }, 10)).toBe("settingUp");
    expect(licenceStatus({ applications: 0, publishedAt: null, daysWaiting: 11 }, 10)).toBe("stalled");
    expect(licenceStatus({ applications: 0, publishedAt: d("2026-10-01"), daysWaiting: null }, 10)).toBe("published");
    expect(licenceStatus({ applications: 3, publishedAt: d("2026-10-01"), daysWaiting: null }, 10)).toBe("live");
  });

  it("a published licence waits nowhere", () => {
    const l = toLicence(svc({ publishedAt: d("2026-10-01") }), undefined, ORDER, 10, NOW, same);
    expect(l.waiting).toBeNull();
    expect(l.daysWaiting).toBeNull();
  });

  it("a licence with applications waits nowhere, even without a publish date (published before data collection)", () => {
    const l = toLicence(svc({ applications: 4 }), undefined, ORDER, 10, NOW, same);
    expect(l.waiting).toBeNull();
    expect(l.daysWaiting).toBeNull();
    expect(l.status).toBe("live");
  });

  it("puts each account's most urgent licence first", () => {
    const m = licencesByAccount(
      [svc({ id: "used", applications: 4, publishedAt: d("2026-10-01") }), svc({ id: "new", addedAt: d("2026-10-29") }), svc({ id: "old" })],
      [],
      ORDER,
      10,
      NOW,
      same,
    );
    expect(m.get("A1")!.map((l) => l.id)).toEqual(["old", "new", "used"]);
  });

  it("gives every sample service a status and a step order consistent with its published date", () => {
    const order = objects(sample.figures["O13.30"]).map((r) => String(r.step)).filter((x) => x !== "Template viewed");
    const m = licencesByAccount(parseServices(sample.lists.services), parseServiceSteps(sample.lists.service_steps), order, 10, NOW, same);
    const all = [...m.values()].flat();
    expect(all.length).toBeGreaterThan(0);
    for (const l of all) {
      expect(["live", "published", "settingUp", "stalled"]).toContain(l.status);
      if (l.publishedAt) expect(l.waiting).toBeNull();
    }
  });
});

describe("source text", () => {
  // A file read in the wrong encoding shows a stray capital A-circumflex before every middle dot.
  // The pattern is built from character codes so this file does not contain what it looks for.
  it("has no text garbled by a wrong encoding, and no byte-order mark", () => {
    const files: string[] = [];
    const walk = (dir: string) => {
      for (const f of readdirSync(dir)) {
        const p = join(dir, f);
        if (statSync(p).isDirectory()) walk(p);
        else if (/\.(tsx?|css|json)$/.test(f)) files.push(p);
      }
    };
    walk(join(__dirname, ".."));
    const c = (code: number) => String.fromCharCode(code);
    const garbled = new RegExp(`${c(0xc2)}[${c(0xa0)}-${c(0xbf)}]|${c(0xe2)}${c(0x20ac)}|${c(0xc3)}[${c(0xa0)}-${c(0xbf)}]|^${c(0xfeff)}`);
    expect(files.filter((p) => garbled.test(readFileSync(p, "utf-8")))).toEqual([]);
  });
});
