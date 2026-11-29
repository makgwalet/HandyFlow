import { describe, expect, it } from "vitest"
import { financialYearStart, takeOnProblem, takeOnTotals, type TakeOnLine } from "./openingBalances.logic"

const L = (accountId: string, debit = "", credit = ""): TakeOnLine => ({ accountId, debit, credit })

describe("financialYearStart", () => {
  it("starts on 1 January for a calendar year", () => {
    expect(financialYearStart(new Date(2026, 10, 23), 1)).toBe("2026-01-01")
  })
  it("starts in the chosen month once it has arrived", () => {
    expect(financialYearStart(new Date(2026, 10, 23), 3)).toBe("2026-03-01")
    expect(financialYearStart(new Date(2026, 2, 1), 3)).toBe("2026-03-01")
  })
  it("started last calendar year before the chosen month", () => {
    expect(financialYearStart(new Date(2026, 1, 28), 3)).toBe("2025-03-01")
  })
  it("falls back to January for a bad month", () => {
    expect(financialYearStart(new Date(2026, 5, 1), 0)).toBe("2026-01-01")
    expect(financialYearStart(new Date(2026, 5, 1), 13)).toBe("2026-01-01")
  })
})

describe("take-on totals", () => {
  it("adds in cents so decimals do not drift", () => {
    expect(takeOnTotals([L("a", "0.10"), L("b", "0.20"), L("c", "", "0.30")])).toEqual({ debits: 0.3, credits: 0.3, difference: 0 })
  })
})

describe("takeOnProblem", () => {
  const today = "2026-11-23"
  const good = [L("bank", "1000"), L("debtors", "500.50"), L("equity", "", "1500.50")]

  it("accepts a balanced take-on", () => { expect(takeOnProblem("2026-03-01", today, good)).toBeNull() })
  it("needs a date that is not in the future", () => {
    expect(takeOnProblem("", today, good)).toMatch(/go-live/)
    expect(takeOnProblem("2026-11-24", today, good)).toMatch(/future/)
  })
  it("ignores completely empty rows", () => { expect(takeOnProblem("2026-03-01", today, [...good, L("")])).toBeNull() })
  it("needs at least one line", () => { expect(takeOnProblem("2026-03-01", today, [L("")])).toMatch(/at least one/) })
  it("names the line that has no account or no amount", () => {
    expect(takeOnProblem("2026-03-01", today, [L("", "5"), L("b", "", "5")])).toBe("Line 1 has no account")
    expect(takeOnProblem("2026-03-01", today, [L("a"), L("b", "", "5")])).toBe("Line 1 has no amount")
  })
  it("refuses a debit and a credit on one line, a repeated account and a negative", () => {
    expect(takeOnProblem("2026-03-01", today, [L("a", "5", "5"), L("b", "", "1")])).toMatch(/both/)
    expect(takeOnProblem("2026-03-01", today, [L("a", "5"), L("a", "", "5")])).toMatch(/repeats/)
    expect(takeOnProblem("2026-03-01", today, [L("a", "-5"), L("b", "", "5")])).toMatch(/negative/)
  })
  it("says how far out of balance it is", () => {
    expect(takeOnProblem("2026-03-01", today, [L("a", "100"), L("b", "", "99.99")])).toBe("Out of balance by R 0.01")
  })
  it("accepts a comma as the decimal mark", () => {
    expect(takeOnProblem("2026-03-01", today, [L("a", "10,50"), L("b", "", "10.50")])).toBeNull()
  })
})
