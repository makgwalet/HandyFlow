import { describe, it, expect } from "vitest"
import { EMPTY_MANDATE, mandateProblem, toPayload, fromMandate } from "./mandate.logic"

const ok = { ...EMPTY_MANDATE, startDate: "2026-01-01" }
describe("mandate logic", () => {
  it("needs a start date", () => expect(mandateProblem(EMPTY_MANDATE)).toMatch(/starts/))
  it("accepts a bare mandate", () => expect(mandateProblem(ok)).toBeNull())
  it("rejects bad dates and limits", () => {
    expect(mandateProblem({ ...ok, endDate: "2025-12-01" })).toMatch(/end date/)
    expect(mandateProblem({ ...ok, minSettlementPct: "0" })).toMatch(/minimum settlement/)
    expect(mandateProblem({ ...ok, minSettlementPct: "120" })).toMatch(/minimum settlement/)
    expect(mandateProblem({ ...ok, maxPlanMonths: "1.5" })).toMatch(/whole number/)
  })
  it("needs the signed reference before enforcing", () => {
    expect(mandateProblem({ ...ok, enforced: true })).toMatch(/reference/)
    expect(mandateProblem({ ...ok, enforced: true, documentReference: "M-1" })).toBeNull()
  })
  it("sends empty fields as null and numbers as numbers", () => {
    expect(toPayload({ ...ok, minSettlementPct: "60", maxPlanMonths: "12" })).toMatchObject({ endDate: null, scopeNote: null, minSettlementPct: 60, maxPlanMonths: 12 })
    expect(fromMandate({ startDate: "2026-01-01", endDate: null, minSettlementPct: 60, enforced: true }).minSettlementPct).toBe("60")
  })
})
