import { describe, expect, it } from "vitest";
import { resolve, type RegistryRow } from "./selection";

const ONE_PARTNER: RegistryRow[] = [
  { instance: "uat-1", partner: "egov", environment: "uat" },
  { instance: "uat-2", partner: "egov", environment: "uat" },
];
const TWO_PARTNERS: RegistryRow[] = [
  { instance: "p1-prod", partner: "p1", environment: "production" },
  { instance: "p2-prod", partner: "p2", environment: "production" },
];

describe("partner and environment choice", () => {
  it("choosing the only partner narrows nothing, so the answers for everything are used", () => {
    expect(resolve({ partner: "egov", env: "all" }, ONE_PARTNER)).toBeUndefined();
  });

  it("choosing one of several partners still narrows to its instances", () => {
    expect(resolve({ partner: "p1", env: "all" }, TWO_PARTNERS)).toEqual({ instances: ["p1-prod"], environment: undefined, key: "p1@all" });
  });

  it("an environment choice always narrows, even with one partner", () => {
    expect(resolve({ partner: "egov", env: "uat" }, ONE_PARTNER)?.environment).toBe("uat");
  });
});
