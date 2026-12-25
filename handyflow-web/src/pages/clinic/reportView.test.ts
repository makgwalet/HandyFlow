import { describe, it, expect } from "vitest"
import { MAX_DAYS, MONEY_COLUMNS, REPORTS, csvUrl, defaultPeriod, formatCell, formatMoney, isoDay, periodProblem, reportParams, reportUrl } from "./reportView"

describe("report period", () => {
  it("starts on the first of this month and ends today", () => {
    expect(defaultPeriod(new Date(2026, 11, 25))).toEqual({ from: "2026-12-01", to: "2026-12-25" })
    expect(defaultPeriod(new Date(2027, 0, 1))).toEqual({ from: "2027-01-01", to: "2027-01-01" })
  })
  it("writes days with two-digit months and days", () => { expect(isoDay(new Date(2026, 0, 5))).toBe("2026-01-05") })
  it("needs both days", () => {
    expect(periodProblem("", "2026-12-01")).toBe("Choose the first and last day of the report.")
    expect(periodProblem("2026-12-01", "")).toBe("Choose the first and last day of the report.")
  })
  it("refuses a first day after the last", () => { expect(periodProblem("2026-12-02", "2026-12-01")).toBe("The first day cannot be after the last day.") })
  it("allows one day and a full 366 days but not 367", () => {
    expect(periodProblem("2026-12-01", "2026-12-01")).toBe("")
    expect(MAX_DAYS).toBe(366)
    expect(periodProblem("2026-01-01", "2027-01-01")).toBe("")          // 366 days
    expect(periodProblem("2026-01-01", "2027-01-02")).toMatch(/at most 366 days/) // 367 days
  })
})

describe("report cells", () => {
  it("shows money with an R and two decimals, and counts as whole numbers", () => {
    expect(formatMoney(0)).toMatch(/^R 0,00$/)
    expect(formatCell("takings", "Cash", 100)).toMatch(/^R 100,00$/)
    expect(formatCell("debtors", "Open claims", 3)).toBe("3")
    expect(formatCell("debtors", "Still owed", 1050.5)).toMatch(/^R 1.050,50$/)
  })
  it("leaves text alone and shows nothing for null", () => {
    expect(formatCell("takings", "Day", "2026-12-10")).toBe("2026-12-10")
    expect(formatCell("takings", "Cash", null)).toBe("")
  })
  it("knows which columns are money for every report", () => {
    expect(REPORTS.map(r => r.key)).toEqual(["takings", "claim-outcomes", "activity", "debtors"])
    expect(MONEY_COLUMNS.activity).toEqual([])
    expect(MONEY_COLUMNS.debtors).toContain("Still owed")
    expect(MONEY_COLUMNS["claim-outcomes"]).toEqual(["Scheme portion"])
    expect(MONEY_COLUMNS.takings).toHaveLength(6)
  })
})

describe("report requests", () => {
  it("sends the period only for reports that use it", () => {
    expect(reportParams("takings", "2026-12-01", "2026-12-25")).toEqual({ from: "2026-12-01", to: "2026-12-25" })
    expect(reportParams("debtors", "2026-12-01", "2026-12-25")).toEqual({})
  })
  it("uses the reports endpoints", () => {
    expect(reportUrl("activity")).toBe("/api/v1/clinic/reports/activity")
    expect(csvUrl("activity")).toBe("/api/v1/clinic/reports/activity/csv")
  })
})
