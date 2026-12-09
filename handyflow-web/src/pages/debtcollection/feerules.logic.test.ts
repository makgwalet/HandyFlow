import { describe, it, expect } from "vitest"
import { ruleProblem, EMPTY_RULE, canApprove, canRetire, amountText, reasonProblem } from "./feerules.logic"

const ok = { ...EMPTY_RULE, code: "LETTER_FEE", description: "Letter of demand", fixedAmount: "150", effectiveFrom: "2026-12-01", legalBasisNote: "Per agreement clause 9" }

describe("feerules.logic", () => {
  it("accepts a complete fixed rule", () => expect(ruleProblem(ok)).toBeNull())
  it("checks each field", () => {
    expect(ruleProblem({ ...ok, code: " " })).toMatch(/code/)
    expect(ruleProblem({ ...ok, description: "" })).toMatch(/Describe/)
    expect(ruleProblem({ ...ok, fixedAmount: "0" })).toMatch(/fixed amount/)
    expect(ruleProblem({ ...ok, calcMethod: "PERCENT_OF_OUTSTANDING", percentOfOutstanding: "101" })).toMatch(/0 and 100/)
    expect(ruleProblem({ ...ok, calcMethod: "PERCENT_OF_OUTSTANDING", percentOfOutstanding: "5" })).toBeNull()
    expect(ruleProblem({ ...ok, maxPerCase: "-1" })).toMatch(/per case/)
    expect(ruleProblem({ ...ok, maxChargesPerMonth: "1.5" })).toMatch(/whole number/)
    expect(ruleProblem({ ...ok, effectiveFrom: "" })).toMatch(/takes effect/)
    expect(ruleProblem({ ...ok, effectiveTo: "2026-11-01" })).toMatch(/before/)
    expect(ruleProblem({ ...ok, legalBasisNote: " " })).toMatch(/lawful/)
  })
  it("status rules and text", () => {
    expect(canApprove("DRAFT")).toBe(true)
    expect(canApprove("APPROVED")).toBe(false)
    expect(canRetire("APPROVED")).toBe(true)
    expect(canRetire("RETIRED")).toBe(false)
    expect(reasonProblem("")).not.toBeNull()
    expect(amountText({ calcMethod: "FIXED", fixedAmount: 150 })).toBe("R 150.00")
    expect(amountText({ calcMethod: "PERCENT_OF_OUTSTANDING", percentOfOutstanding: 5 })).toBe("5% of the amount outstanding")
  })
})
