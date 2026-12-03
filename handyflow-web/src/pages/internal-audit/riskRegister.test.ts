import { describe, it, expect } from "vitest"
import { ratingOf, riskPayload, coverLabel, labelOf, CONTROL_FREQUENCIES } from "./riskRegister.logic"

const base = { universeEntryId: "", title: "Duplicate supplier payments", description: "", category: "FINANCIAL", ownerId: "", likelihood: 3, impact: 4, residualLikelihood: "", residualImpact: "", status: "OPEN" }

describe("risk register helpers", () => {
  it("bands scores like the server", () => {
    expect([ratingOf(1, 4), ratingOf(1, 5), ratingOf(3, 3), ratingOf(2, 5), ratingOf(4, 4), ratingOf(5, 4)]).toEqual(["LOW", "MEDIUM", "MEDIUM", "HIGH", "HIGH", "CRITICAL"])
  })
  it("sends blank optional fields as null and residual only when both are given", () => {
    const p = riskPayload(base)
    expect(p.universeEntryId).toBeNull(); expect(p.ownerId).toBeNull(); expect(p.description).toBeNull()
    expect(p.residualLikelihood).toBeNull(); expect(p.residualImpact).toBeNull()
    expect(riskPayload({ ...base, residualLikelihood: "2" }).residualLikelihood).toBeNull()
    const both = riskPayload({ ...base, residualLikelihood: "2", residualImpact: "3" })
    expect([both.residualLikelihood, both.residualImpact]).toEqual([2, 3])
  })
  it("labels control cover", () => {
    expect(coverLabel(0, true)).toBe("No active control")
    expect(coverLabel(0, false)).toBe("No control linked")
    expect(coverLabel(1, false)).toBe("1 control")
    expect(coverLabel(3, false)).toBe("3 controls")
  })
  it("labels values and falls back to the raw value", () => {
    expect(labelOf(CONTROL_FREQUENCIES, "AD_HOC")).toBe("Ad hoc")
    expect(labelOf(CONTROL_FREQUENCIES, "X")).toBe("X")
    expect(labelOf(CONTROL_FREQUENCIES, null)).toBe("")
  })
})
