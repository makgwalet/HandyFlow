import { describe, expect, it } from "vitest"
import { nextStep, ruleStateText } from "./taxRules.logic"

describe("taxRules.logic", () => {
  it("says pending until approved", () => {
    expect(ruleStateText("TAX_RULES_PENDING_APPROVAL")).toMatch(/pending approval/)
    expect(ruleStateText(undefined)).toMatch(/pending approval/)
    expect(ruleStateText("APPROVED")).toMatch(/approved and in force/)
  })
  it("offers submit for a draft, a decision for a submitted set, nothing otherwise", () => {
    expect(nextStep("DRAFT")).toBe("submit")
    expect(nextStep("SUBMITTED")).toBe("decide")
    for (const s of ["APPROVED", "REJECTED", "RETIRED"]) expect(nextStep(s)).toBeNull()
  })
})
