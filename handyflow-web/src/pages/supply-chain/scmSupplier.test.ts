import { describe, it, expect } from "vitest"
import { actionsFor, docProblem, docLabel, overallLabel } from "./scmSupplier"

describe("supplier lifecycle", () => {
  it("offers the moves the server allows", () => {
    expect(actionsFor("PENDING_APPROVAL").map((a) => a.path)).toEqual(["approve", "reject"])
    expect(actionsFor("ACTIVE").map((a) => a.path)).toEqual(["suspend", "block", "deactivate"])
    expect(actionsFor("SUSPENDED").map((a) => a.path)).toContain("reinstate")
    expect(actionsFor("INACTIVE").map((a) => a.path)).toEqual(["reopen"])
    expect(actionsFor("WHATEVER")).toEqual([])
  })
  it("asks for a reason on everything except approve", () => {
    expect(actionsFor("PENDING_APPROVAL").find((a) => a.path === "approve")?.needsReason).toBe(false)
    expect(actionsFor("ACTIVE").every((a) => a.needsReason)).toBe(true)
  })
})

describe("supplier documents", () => {
  it("needs an expiry date for the types that expire", () => {
    expect(docProblem("TAX_CLEARANCE", "", "")).toMatch(/expiry/)
    expect(docProblem("TAX_CLEARANCE", "2027-01-01", "2026-01-01")).toBeNull()
    expect(docProblem("VAT_REGISTRATION", "", "")).toBeNull()
  })
  it("refuses an expiry before the issue date and a missing type", () => {
    expect(docProblem("OTHER", "2026-01-01", "2026-06-01")).toMatch(/before/)
    expect(docProblem("", "", "")).toMatch(/type/)
  })
  it("has plain names", () => {
    expect(docLabel("BBBEE_CERTIFICATE")).toBe("B-BBEE certificate")
    expect(overallLabel("NON_COMPLIANT")).toBe("Not compliant")
  })
})
