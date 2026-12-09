import { describe, it, expect } from "vitest"
import { hasTier, usageText } from "./entitlement.logic"

describe("entitlement.logic", () => {
  it("shows usage against the limit, or no limit", () => { expect(usageText({ used: 12, limit: 20 })).toBe("12 of 20"); expect(usageText({ used: 12, limit: null })).toBe("12 (no limit)") })
  it("only shows when a tier is assigned and the shape is right", () => {
    expect(hasTier(null)).toBe(false)
    expect(hasTier({ tier: null, limits: [] })).toBe(false)
    expect(hasTier({ tier: "TEAM" })).toBe(false)
    expect(hasTier({ tier: "TEAM", limits: [] })).toBe(true)
  })
})
