import { describe, expect, it } from "vitest"
import { hasOverrideReason, submitWarnings } from "./tender.logic"

const ready = { versionNo: 3, submissionReady: true }

describe("submitWarnings", () => {
  it("is empty when requirements are settled and the newest package is ready and current", () => {
    expect(submitWarnings([ready], [{ status: "MET" }, { status: "NOT_APPLICABLE" }])).toEqual([])
  })
  it("counts missing and unreviewed requirements, singular and plural", () => {
    expect(submitWarnings([ready], [{ status: "MISSING" }, { status: "PENDING_REVIEW" }, { status: "PENDING_REVIEW" }]))
      .toEqual(["1 requirement is marked Missing.", "2 requirements have not been reviewed yet."])
  })
  it("says so when there is no package", () => {
    expect(submitWarnings([], [])).toEqual(["No submission package has been built for this tender."])
  })
  it("judges only the newest package: draft and out of date", () => {
    const w = submitWarnings([{ versionNo: 1, submissionReady: true }, { versionNo: 2, submissionReady: false, stale: true, staleReasons: ["The pricing changed"] }])
    expect(w).toEqual([
      "The newest package (version 2) is a draft and is not marked ready to submit.",
      "The newest package (version 2) is out of date. The pricing changed.",
    ])
  })
})

describe("hasOverrideReason", () => {
  it("needs ten characters once trimmed", () => {
    expect(hasOverrideReason("")).toBe(false)
    expect(hasOverrideReason("   short   ")).toBe(false)
    expect(hasOverrideReason("Authority accepted it by email")).toBe(true)
  })
})
