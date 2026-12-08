import { describe, expect, it } from "vitest";
import { readFileSync, readdirSync } from "node:fs";
import { join } from "node:path";
import en from "../locales/en.json";
import { byUrgency, nextStep, parseAccounts, parseServiceSteps, statusOf, stepNumber } from "./accounts";
import { median, objects, time } from "./table";
import { weekOf, weekly } from "./weeks";
import { sample } from "../api/sample";

describe("headline environment in words", () => {
  it("says production unless eGov set another environment", async () => {
    const { headlineWords } = await import("./format");
    await import("../i18n");
    expect(headlineWords(undefined)).toBe("production");
    expect(headlineWords("production")).toBe("production");
    expect(headlineWords("uat")).not.toBe("production");
    expect(en.scope.noteAll).toContain("{{env}}");
  });
});

describe("rows and times", () => {
  it("reads rows by column name", () => {
    expect(objects({ id: "x", title: "", columns: ["a", "b"], rows: [[1, "z"]] })).toEqual([{ a: 1, b: "z" }]);
  });
  it("reads PostHog's 1970 placeholder as no time", () => {
    expect(time("1970-01-01T00:00:00Z")).toBeNull();
    expect(time(null)).toBeNull();
    expect(time("2026-10-18 15:38:33")?.toISOString()).toBe("2026-10-18T15:38:33.000Z");
  });
  it("takes the middle value", () => {
    expect(median([5, 1, 3])).toBe(3);
    expect(median([4, 1, 3, 2])).toBe(2.5);
    expect(median([])).toBeNull();
  });
});

describe("accounts", () => {
  it("reads the step number from the funnel label", () => {
    expect(stepNumber("6 first certificate")).toBe(6);
    expect(stepNumber("0 no create event")).toBe(0);
    expect(stepNumber(null)).toBe(0);
  });
  it("shows no days at a step for an account with no known step (PostHog would count from 1970)", () => {
    const [a] = parseAccounts({
      id: "A08", title: "", columns: ["account_id", "furthest_step", "days_at_step"],
      rows: [["SCREEN_ONLY", "0 no create event", 20781]],
    });
    expect(a.status).toBe("noRecord");
    expect(a.daysAtStep).toBeNull();
  });
  it("gives one status per account, live before stuck", () => {
    expect(statusOf({ step: 6, stalled: false, dormant: false })).toBe("live");
    expect(statusOf({ step: 5, stalled: false, dormant: true })).toBe("dormant");
    expect(statusOf({ step: 3, stalled: true, dormant: false })).toBe("stalled");
    expect(statusOf({ step: 3, stalled: false, dormant: false })).toBe("settingUp");
    expect(statusOf({ step: 0, stalled: false, dormant: false })).toBe("noRecord");
  });
  it("agrees with the figures on the sample (stuck = S01, quiet = A13, steps = O01)", () => {
    const accounts = parseAccounts(sample.lists.accounts);
    const ids = (figure: string) => objects(sample.figures[figure]).map((r) => r.account_id).sort();
    expect(accounts.filter((a) => a.stalled).map((a) => a.id).sort()).toEqual(ids("S01.30"));
    expect(accounts.filter((a) => a.dormant).map((a) => a.id).sort()).toEqual(ids("A13.30"));
    for (const r of objects(sample.figures["O01.30"])) {
      expect(accounts.filter((a) => a.step === stepNumber(r.furthest_step)).length).toBe(r.accounts);
    }
  });
  it("puts the longest-stuck account first", () => {
    const accounts = parseAccounts(sample.lists.accounts).sort(byUrgency);
    expect(accounts[0].status).toBe("stalled");
    const stuck = accounts.filter((a) => a.status === "stalled");
    expect(stuck.map((a) => a.daysAtStep)).toEqual([...stuck.map((a) => a.daysAtStep)].sort((x, y) => (y ?? 0) - (x ?? 0)));
  });
  it("finds where an unpublished service waits", () => {
    const order = ["Template viewed", "Template added", "Categories configured", "Form configured", "Service published"];
    const [s] = parseServiceSteps({
      id: "service_steps",
      title: "",
      columns: ["account_id", "service_id", "step", "first_at"],
      rows: [
        ["A", "S", "Template added", "2026-10-01T00:00:00Z"],
        ["A", "S", "Categories configured", "2026-10-02T00:00:00Z"],
      ],
    });
    expect(nextStep(order, s)).toBe("Form configured");
    s.reached.set("Service published", null);
    expect(nextStep(order, s)).toBeNull();
  });
});

describe("weeks", () => {
  it("starts weeks on Monday", () => {
    expect(weekOf("2026-10-18")).toBe("2026-10-12"); // a Sunday
    expect(weekOf("2026-10-12")).toBe("2026-10-12");
  });
  it("keeps empty weeks visible", () => {
    expect(weekly([{ day: "2026-10-01", applications: 2 }, { day: "2026-10-20", applications: 1 }])).toEqual([
      { week: "2026-09-28", applications: 2 },
      { week: "2026-10-05", applications: 0 },
      { week: "2026-10-12", applications: 0 },
      { week: "2026-10-19", applications: 1 },
    ]);
  });
});

describe("coverage", () => {
  // Every figure is one file in the dashboard service: A03-total-accounts.sql is figure A03.
  const ids = readdirSync(join(__dirname, "../../../dashboard/src/main/resources/queries/figures")).map((f) => f.split("-")[0]);
  const screens = ["../screens", "../components"]
    .flatMap((dir) => readdirSync(join(__dirname, dir)).map((f) => readFileSync(join(__dirname, dir, f), "utf-8")))
    .join("\n");
  // Issues marked as needing eGov and eGov's follow-ups need lists eGov keeps by hand; their cards wait for such a list.
  const notShown = ["S06", "S09"];
  it("shows every figure on some page", () => {
    expect(ids.filter((id) => !notShown.includes(id) && !screens.includes(`"${id}"`))).toEqual([]);
  });
  it("explains every figure in plain words", () => {
    const how = (en as { figure: Record<string, string> }).figure;
    expect(ids.filter((id) => !how[id])).toEqual([]);
    // no formulas or internal codes in the explanations
    for (const id of ids) expect(how[id]).not.toMatch(/[÷=]|\b[A-Z]\d{2}\b|_/);
  });
});
