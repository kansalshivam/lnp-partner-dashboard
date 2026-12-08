import { describe, expect, it } from "vitest";
import { parseAccounts } from "./accounts";
import { people, summarise, sumFor } from "./scope";
import { objects } from "./table";
import { sample } from "../api/sample";

describe("people counts", () => {
  it("hides counts of one to four people", () => {
    expect(people(0)).toBe("0");
    expect(people(1)).toBe("<5");
    expect(people(4)).toBe("<5");
    expect(people(5)).toBe("5");
    expect(people(null)).toBe("—");
  });
});

describe("instance summary", () => {
  const accounts = parseAccounts(sample.lists.accounts);
  it("adds up to the whole platform", () => {
    const instances = [...new Set(accounts.map((a) => a.instance))];
    const parts = instances.map((i) => summarise(i, accounts));
    expect(parts.reduce((s, p) => s + p.accounts, 0)).toBe(accounts.length);
    expect(parts.reduce((s, p) => s + p.stalled, 0)).toBe(objects(sample.figures["S01.30"]).length);
  });
  it("agrees with the accounts-per-instance figure (A10)", () => {
    for (const r of objects(sample.figures["A10.30"])) {
      expect(summarise(String(r.instance_id), accounts).accounts).toBe(r.accounts);
    }
  });
  it("sums an account figure for the given accounts only", () => {
    const u03 = objects(sample.figures["U03.30"]);
    const one = accounts.filter((a) => a.id === "ACC17");
    expect(sumFor(u03, one, "certificates")).toBe(
      u03.filter((r) => r.account_id === "ACC17").reduce((s, r) => s + Number(r.certificates), 0),
    );
  });
});
