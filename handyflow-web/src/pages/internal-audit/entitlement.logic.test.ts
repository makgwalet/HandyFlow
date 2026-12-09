import { describe, expect, it } from "vitest"
import { enforcementText, limitText, pct, priceText, warnings, type TierLimit, type TierView } from "./entitlement.logic"

const l = (key: string, label: string, limit: number | null, used: number, status: TierLimit["status"]): TierLimit => ({ key, label, limit, used, status })
const view = (limits: TierLimit[], over: Partial<TierView> = {}): TierView => ({ tier: "PROFESSIONAL", tierName: "Professional", enforcement: "OFF", limits, price: null, upgradeTo: null, warning: false, note: "", ...over })

describe("limitText and pct", () => {
  it("shows used of limit, or just used with no limit", () => {
    expect(limitText(l("USERS", "people", 15, 12, "NEAR"))).toBe("12 of 15")
    expect(limitText(l("STORAGE_MB", "MB", 500, 20, "OK"))).toBe("20 of 500 MB")
    expect(limitText(l("USERS", "people", null, 4, "NO_LIMIT"))).toBe("4")
  })
  it("caps the bar at 100 and is zero without a limit", () => {
    expect(pct(l("USERS", "p", 10, 12, "OVER"))).toBe(100)
    expect(pct(l("USERS", "p", null, 12, "NO_LIMIT"))).toBe(0)
    expect(pct(l("USERS", "p", 10, 8, "NEAR"))).toBe(80)
  })
})

describe("warnings", () => {
  it("lists only what needs attention, worst first", () => {
    const w = warnings(view([l("USERS", "people with access", 15, 12, "NEAR"), l("LEGAL_ENTITIES", "legal entities", 30, 31, "OVER"), l("ACTIVE_ENGAGEMENTS", "active engagements", 50, 3, "OK")]))
    expect(w).toHaveLength(2)
    expect(w[0]).toContain("over the limit for legal entities")
    expect(w[1]).toContain("nearly at the limit for people with access")
  })
  it("says at the limit at one hundred percent", () => {
    expect(warnings(view([l("USERS", "people", 15, 15, "AT_LIMIT")]))[0]).toContain("at the limit")
  })
  it("has nothing to say when all is well", () => { expect(warnings(view([l("USERS", "p", 15, 1, "OK")]))).toEqual([]) })
})

describe("priceText", () => {
  it("marks a proposed price and handles negotiated and none", () => {
    expect(priceText({ monthlyExclVat: 3999, approved: false })).toContain("not yet confirmed")
    expect(priceText({ monthlyExclVat: 3999, approved: true })).not.toContain("not yet")
    expect(priceText({ monthlyExclVat: null, approved: false })).toContain("contract")
    expect(priceText(null)).toBeNull()
  })
})

describe("enforcementText", () => {
  it("says what happens at a limit", () => {
    expect(enforcementText(view([], { tier: null }))).toContain("nothing is limited")
    expect(enforcementText(view([], { enforcement: "ENFORCE" }))).toContain("refused")
    expect(enforcementText(view([], { enforcement: "MONITOR" }))).toContain("Nothing is blocked")
  })
})
