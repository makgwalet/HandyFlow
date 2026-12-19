import { describe, it, expect } from "vitest"
import { isoDay, defaultRange, rangeProblem } from "./posSalesReport.logic"

describe("posSalesReport helpers", () => {
  it("formats the local day, not the UTC day", () => {
    expect(isoDay(new Date(2026, 11, 1, 0, 30))).toBe("2026-12-01")
    expect(isoDay(new Date(2026, 0, 9, 23, 59))).toBe("2026-01-09")
  })
  it("defaults to the last 7 days including today", () => {
    expect(defaultRange(new Date(2026, 11, 16, 12))).toEqual({ from: "2026-12-10", to: "2026-12-16" })
    expect(defaultRange(new Date(2026, 0, 3, 12))).toEqual({ from: "2025-12-28", to: "2026-01-03" })
  })
  it("refuses ranges the server would refuse", () => {
    expect(rangeProblem("", "2026-01-01")).not.toBeNull()
    expect(rangeProblem("2026-02-01", "2026-01-01")).not.toBeNull()
    expect(rangeProblem("2026-01-01", "2026-12-31")).toBeNull()
    expect(rangeProblem("2026-01-01", "2027-01-02")).not.toBeNull()
    expect(rangeProblem("2026-01-01", "2026-01-01")).toBeNull()
  })
})
