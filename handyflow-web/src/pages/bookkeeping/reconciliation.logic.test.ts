import { describe, expect, it } from "vitest"
import { amountOf, isClean, lastMonth, reviewBody, reviewState, signProblem, type ReconFigures } from "./reconciliation.logic"

const base: ReconFigures = { year: 2026, month: 10, statementOpening: 1000, statementClosing: 1650, linesIn: 900, linesOut: 250, statementDifference: 0, bookBalance: 1650, bookDifference: 0, unreconciled: 0, suggestedOpening: null }

describe("reconciliation record", () => {
  it("reads typed amounts", () => {
    expect(amountOf("1650")).toBe(1650)
    expect(amountOf("R 1 650,50")).toBe(1650.5)
    expect(amountOf("-20.1")).toBe(-20.1)
    expect(amountOf("abc")).toBeNull()
    expect(amountOf("")).toBeNull()
    expect(amountOf("1.234")).toBeNull()
  })
  it("a clean month needs no note", () => {
    expect(isClean(base)).toBe(true)
    expect(signProblem(base, "")).toBeNull()
  })
  it("differences or open lines need a reason", () => {
    expect(signProblem({ ...base, unreconciled: 2 }, "short")).not.toBeNull()
    expect(signProblem({ ...base, statementDifference: 250 }, "Lines missing from import")).toBeNull()
    expect(signProblem({ ...base, bookDifference: -5 }, "")).not.toBeNull()
  })
  it("waits for balances", () => {
    expect(signProblem(undefined, "")).not.toBeNull()
    expect(signProblem({ ...base, statementDifference: null }, "a long enough note")).not.toBeNull()
  })
  it("last month wraps the year", () => { expect(lastMonth(new Date(2026, 0, 15))).toEqual({ year: 2025, month: 12 }) })
})

describe("review by a second person", () => {
  it("tells where a reconciliation stands", () => {
    expect(reviewState({ current: true, reviewedAt: null })).toBe("AWAITING")
    expect(reviewState({ current: true, reviewedAt: "2026-11-03T08:00:00Z" })).toBe("REVIEWED")
    expect(reviewState({ current: false, reviewedAt: null })).toBe("REPLACED")
    expect(reviewState({ current: false, reviewedAt: "2026-11-03T08:00:00Z" })).toBe("REPLACED")
  })
  it("sends the reason trimmed, or null", () => {
    expect(reviewBody("  Because  ")).toEqual({ note: "Because" })
    expect(reviewBody("   ")).toEqual({ note: null })
  })
})
