import { describe, it, expect } from "vitest"
import { pct, coverageNote, type MarginLine } from "./posMargin"

const t = (o: Partial<MarginLine>): MarginLine => ({ key: "ALL", label: "All", qty: 1, revenue: 1000, unknownCostRevenue: 0, cost: 600, margin: 400, marginPct: 40, ...o })

describe("posMargin helpers", () => {
  it("shows a dash, not 0%, when no cost was known", () => {
    expect(pct(null)).toBe("—")
    expect(pct(undefined)).toBe("—")
    expect(pct(0)).toBe("0.0%")
    expect(pct(37.84)).toBe("37.8%")
  })
  it("says nothing when every sale had a cost", () => {
    expect(coverageNote(t({}))).toBeNull()
    expect(coverageNote(t({ revenue: 0 }))).toBeNull()
  })
  it("says how much revenue is left out of the margin", () => {
    expect(coverageNote(t({ unknownCostRevenue: 250 }))).toBe("25% of the revenue is on items whose cost was not known when they were sold, so it is left out of the margin.")
  })
})
