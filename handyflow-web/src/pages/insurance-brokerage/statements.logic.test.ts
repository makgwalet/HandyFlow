import { describe, expect, it } from "vitest"
import { differenceLabel, lineProblem, statementProblem } from "./statements.logic"

describe("statement entry", () => {
  const ok = { insurerId: "i1", reference: "STM-1", date: "2026-12-01" }
  it("accepts a normal statement", () => expect(statementProblem(ok)).toBeNull())
  it("needs an insurer, a reference and a date", () => {
    expect(statementProblem({ ...ok, insurerId: "" })).not.toBeNull()
    expect(statementProblem({ ...ok, reference: "  " })).not.toBeNull()
    expect(statementProblem({ ...ok, date: "" })).not.toBeNull()
  })
  it("refuses a reference over 60 characters", () => expect(statementProblem({ ...ok, reference: "x".repeat(61) })).not.toBeNull())
})

describe("statement line entry", () => {
  it("accepts a payment and a charge back", () => {
    expect(lineProblem({ policyNumber: "P1", amount: "90.5" })).toBeNull()
    expect(lineProblem({ policyNumber: "", amount: "-12" })).toBeNull()
  })
  it("refuses zero, empty and words", () => {
    for (const a of ["0", "", "abc"]) expect(lineProblem({ policyNumber: "P1", amount: a })).not.toBeNull()
  })
})

describe("difference wording", () => {
  it("says matches, more or short", () => {
    expect(differenceLabel(100, 100)).toBe("Matches")
    expect(differenceLabel(100, 90)).toBe("Short by R10.00")
    expect(differenceLabel(100, 110.5)).toBe("Paid R10.50 more")
  })
  it("does not show a difference from rounding noise", () => expect(differenceLabel(0.3, 0.1 + 0.2)).toBe("Matches"))
})
