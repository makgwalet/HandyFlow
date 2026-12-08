import { describe, it, expect } from "vitest"
import { ratingOf, riskPayload, coverLabel, labelOf, CONTROL_FREQUENCIES, testStatusLabel, testProblem, testPayload, registerHint } from "./riskRegister.logic"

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


const tf = { testType: "OPERATING", result: "EFFECTIVE", testedOn: "2026-12-01", sampleSize: "25", exceptionsFound: "0", notes: "" }

describe("control tests", () => {
  it("labels how current testing is", () => {
    expect(testStatusLabel("NEVER_TESTED")).toBe("Never tested")
    expect(testStatusLabel(undefined)).toBe("Never tested")
    expect(testStatusLabel("CURRENT", "2026-12-01", "EFFECTIVE")).toBe("Tested 2026-12-01 · effective")
    expect(testStatusLabel("STALE", "2025-01-01", "PARTLY_EFFECTIVE")).toBe("Last test over a year ago (partly effective, 2025-01-01)")
  })
  it("accepts a clean effective test with no notes", () => {
    expect(testProblem(tf, "2026-12-08")).toBeNull()
  })
  it("rejects future dates, bad numbers and more exceptions than sample", () => {
    expect(testProblem({ ...tf, testedOn: "" }, "2026-12-08")).toContain("date")
    expect(testProblem({ ...tf, testedOn: "2026-12-09" }, "2026-12-08")).toContain("future")
    expect(testProblem({ ...tf, sampleSize: "-1" }, "2026-12-08")).toContain("whole numbers")
    expect(testProblem({ ...tf, sampleSize: "2.5" }, "2026-12-08")).toContain("whole numbers")
    expect(testProblem({ ...tf, sampleSize: "5", exceptionsFound: "6" }, "2026-12-08")).toContain("more exceptions")
  })
  it("needs notes unless the control is fully effective", () => {
    expect(testProblem({ ...tf, result: "INEFFECTIVE", notes: "short" }, "2026-12-08")).toContain("Say what was found")
    expect(testProblem({ ...tf, result: "INEFFECTIVE", notes: "Four of ten had no second approver" }, "2026-12-08")).toBeNull()
  })
  it("sends blanks as null and numbers as numbers", () => {
    const p = testPayload({ ...tf, sampleSize: "", exceptionsFound: "", notes: "  " })
    expect([p.sampleSize, p.exceptionsFound, p.notes]).toEqual([null, null, null])
    expect(testPayload(tf).sampleSize).toBe(25)
  })
  it("hints on an area only when the register rates it higher", () => {
    expect(registerHint({ registerHigher: false, registerRiskLevel: "HIGH", registerRiskCount: 2, currentRiskLevel: "HIGH" })).toBeNull()
    expect(registerHint({ registerHigher: true, registerRiskLevel: "HIGH", registerRiskCount: 2, currentRiskLevel: "MEDIUM" })).toBe("Risk register says HIGH (2 open risks); assessed MEDIUM")
    expect(registerHint({ registerHigher: true, registerRiskLevel: "MEDIUM", registerRiskCount: 1, currentRiskLevel: null })).toBe("Risk register says MEDIUM (1 open risk); not yet assessed")
    expect(registerHint({ currentRiskLevel: null })).toBeNull()
  })
})

import { acceptanceProblem, acceptanceBody, acceptedLabel, statusChoices, latestAcceptDate } from "./riskRegister.logic"

describe("accepting a risk", () => {
  const today = "2026-12-08", reason = "Cost of fixing the legacy interface outweighs the exposure"
  it("accepts a good request", () => {
    expect(acceptanceProblem("OPEN", reason, "2027-06-01", today)).toBeNull()
    expect(acceptanceProblem("OPEN", reason, latestAcceptDate(today), today)).toBeNull()
  })
  it("refuses a risk that is not open, a short reason and bad dates", () => {
    expect(acceptanceProblem("ACCEPTED", reason, "2027-06-01", today)).toContain("open")
    expect(acceptanceProblem("OPEN", "too short", "2027-06-01", today)).toContain("20 to 500")
    expect(acceptanceProblem("OPEN", reason, "", today)).toContain("date")
    expect(acceptanceProblem("OPEN", reason, today, today)).toContain("after today")
    expect(acceptanceProblem("OPEN", reason, "2027-12-09", today)).toContain("at most a year")
  })
  it("works out the latest date across a year end", () => {
    expect(latestAcceptDate("2026-12-08")).toBe("2027-12-08")
    expect(latestAcceptDate("2027-03-01")).toBe("2028-02-29")
  })
  it("builds the body and labels accepted risks", () => {
    expect(acceptanceBody({ reason: " why ", until: "2027-01-01" })).toEqual({ reason: "why", acceptedUntil: "2027-01-01" })
    expect(acceptedLabel("ACCEPTED", "2027-01-01")).toBe("Accepted until 2027-01-01")
    expect(acceptedLabel("ACCEPTED", null)).toBe("Accepted (no end date recorded)")
    expect(acceptedLabel("OPEN", "2027-01-01")).toBe("")
  })
  it("offers Accepted on the edit form only to a risk that already has it", () => {
    expect(statusChoices("OPEN")).toEqual(["OPEN", "CLOSED"])
    expect(statusChoices("ACCEPTED")).toEqual(["OPEN", "ACCEPTED", "CLOSED"])
  })
})
