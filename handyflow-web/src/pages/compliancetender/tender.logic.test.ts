import { describe, expect, it } from "vitest"
import { hasOverrideReason, isRequirementDowngrade, isSubmissionBlocked, submitBlockers, submitNotes, submitWarnings } from "./tender.logic"

describe("submitBlockers", () => {
  it("is empty when everything mandatory is settled", () => {
    expect(submitBlockers([{ status: "MET" }, { status: "NOT_APPLICABLE", mandatory: true }])).toEqual([])
  })
  it("counts mandatory lines that are missing or unreviewed, treating an unflagged line as mandatory", () => {
    expect(submitBlockers([{ status: "MISSING" }, { status: "PENDING_REVIEW", mandatory: true }, { status: "PENDING_REVIEW" }]))
      .toEqual(["1 mandatory requirement is marked Missing.", "2 mandatory requirements have not been reviewed yet."])
  })
  it("ignores optional lines", () => {
    expect(submitBlockers([{ status: "MISSING", mandatory: false }])).toEqual([])
  })
  it("names a disqualifying requirement that is not met, and does not also count it as mandatory", () => {
    expect(submitBlockers([{ description: "Valid tax clearance", status: "MISSING", mandatory: true, disqualifying: true }]))
      .toEqual(["1 disqualifying requirement is not met (Valid tax clearance), so the bid would be ineligible."])
  })
  it("a disqualifying line blocks even when marked optional", () => {
    expect(submitBlockers([{ description: "CIDB grade", status: "PENDING_REVIEW", mandatory: false, disqualifying: true }])).toHaveLength(1)
  })
})

describe("submitNotes", () => {
  it("only mentions optional lines that are still open", () => {
    expect(submitNotes([{ status: "MISSING", mandatory: false }, { status: "PENDING_REVIEW", mandatory: false }, { status: "MISSING" }])).toEqual(["2 optional requirements are still open."])
    expect(submitNotes([{ status: "MET", mandatory: false }])).toEqual([])
  })
})

describe("submitWarnings", () => {
  const ready = { versionNo: 3, submissionReady: true }
  it("is empty when the newest package is ready and current", () => {
    expect(submitWarnings([ready])).toEqual([])
  })
  it("says so when there is no package", () => {
    expect(submitWarnings([])).toEqual(["No submission package has been built for this tender."])
  })
  it("judges only the newest package: draft and out of date", () => {
    const w = submitWarnings([{ versionNo: 1, submissionReady: true }, { versionNo: 2, submissionReady: false, stale: true, staleReasons: ["The pricing changed"] }])
    expect(w).toEqual([
      "The newest package (version 2) is a draft and is not marked ready to submit.",
      "The newest package (version 2) is out of date. The pricing changed.",
    ])
  })
})

describe("isRequirementDowngrade", () => {
  it("is true only when a line becomes less strict", () => {
    expect(isRequirementDowngrade({ mandatory: true, disqualifying: false }, { mandatory: false, disqualifying: false })).toBe(true)
    expect(isRequirementDowngrade({ mandatory: true, disqualifying: true }, { mandatory: true, disqualifying: false })).toBe(true)
    expect(isRequirementDowngrade({ mandatory: false, disqualifying: false }, { mandatory: true, disqualifying: true })).toBe(false)
  })
})

describe("hasOverrideReason", () => {
  it("needs ten characters once trimmed", () => {
    expect(hasOverrideReason("")).toBe(false)
    expect(hasOverrideReason("   short   ")).toBe(false)
    expect(hasOverrideReason("Authority accepted it by email")).toBe(true)
  })
})

describe("isSubmissionBlocked", () => {
  it("recognises the server's refusal to submit with open requirements", () => {
    expect(isSubmissionBlocked("This tender is not ready to submit: 1 requirement is marked Missing. To submit anyway, give a reason of at least 10 characters.")).toBe(true)
  })
  it("ignores every other message", () => {
    expect(isSubmissionBlocked("Cannot transition tender from DRAFT to SUBMITTED")).toBe(false)
    expect(isSubmissionBlocked(undefined)).toBe(false)
    expect(isSubmissionBlocked("")).toBe(false)
  })
})
