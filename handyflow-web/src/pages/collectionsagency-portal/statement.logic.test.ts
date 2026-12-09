import { describe, it, expect } from "vitest"
import { adds, defaultPeriod, previousMonth, periodProblem, lineLabel, fmtMoney, type Statement } from "./statement.logic"

const st = (o: Partial<Statement> = {}): Statement => ({ from: "2026-11-01", to: "2026-11-30", openingBalance: 1000, received: 700, reversed: 0, paidToClient: 900, closingBalance: 800, lines: [], ...o })

describe("statement logic", () => {
  it("defaults to this month so far and offers last month", () => {
    expect(defaultPeriod(new Date(2026, 11, 9))).toEqual({ from: "2026-12-01", to: "2026-12-09" })
    expect(previousMonth(new Date(2026, 11, 9))).toEqual({ from: "2026-11-01", to: "2026-11-30" })
    expect(previousMonth(new Date(2026, 0, 15))).toEqual({ from: "2025-12-01", to: "2025-12-31" })
  })
  it("checks the period", () => {
    expect(periodProblem("", "2026-11-30")).toMatch(/Choose/)
    expect(periodProblem("2026-11-30", "2026-11-01")).toMatch(/cannot be before/)
    expect(periodProblem("2026-11-01", "2026-11-30")).toBeNull()
  })
  it("never presents a statement that does not add up", () => {
    expect(adds(st())).toBe(true)
    expect(adds(st({ closingBalance: 801 }))).toBe(false)
    expect(adds(st({ openingBalance: 0.1, received: 0.2, paidToClient: 0, closingBalance: 0.3 }))).toBe(true)
  })
  it("labels each kind of line, including a reversal", () => {
    expect(lineLabel("RECEIPT")).toBe("Payment received")
    expect(lineLabel("REVERSAL")).toBe("Payment reversed")
    expect(lineLabel("REMITTANCE")).toMatch(/Paid to you/)
    expect(fmtMoney(1)).toMatch(/1/)
  })
})
