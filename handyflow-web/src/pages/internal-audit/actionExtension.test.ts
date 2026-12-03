import { describe, it, expect } from "vitest"
import { requestProblem, needsHeadOfAudit, canRequest, canDecide, isRequester, extendedLabel } from "./actionExtension.logic"

const reason = "Supplier delivery slipped to January"

describe("action extension helpers", () => {
  it("checks the request like the server", () => {
    expect(requestProblem("2026-12-10", "2027-01-15", reason, "2026-12-03")).toBeNull()
    expect(requestProblem("2026-12-10", "", reason, "2026-12-03")).not.toBeNull()
    expect(requestProblem("2026-12-10", "2026-12-10", reason, "2026-12-03")).not.toBeNull()
    expect(requestProblem("2026-12-10", "2026-12-05", reason, "2026-12-03")).not.toBeNull()
    expect(requestProblem("2026-11-01", "2026-12-20", reason, "2026-12-03")).toBeNull()
    expect(requestProblem("2026-11-01", "2026-11-20", reason, "2026-12-03")).not.toBeNull()
    expect(requestProblem("2026-12-10", "2027-01-15", "short", "2026-12-03")).not.toBeNull()
    expect(requestProblem("2026-12-10", "2027-01-15", "x".repeat(501), "2026-12-03")).not.toBeNull()
  })
  it("sends the third extension to the head of audit", () => {
    expect([0, 1, 2, 3].map(needsHeadOfAudit)).toEqual([false, false, true, true])
  })
  it("lets the owner or a manager ask, once, for an open action", () => {
    const a = { status: "OPEN", owner: "u1" }
    expect(canRequest(a, "u1", false, false)).toBe(true)
    expect(canRequest(a, "u2", false, false)).toBe(false)
    expect(canRequest(a, "u2", true, false)).toBe(true)
    expect(canRequest(a, "u1", true, true)).toBe(false)
    expect(canRequest({ status: "COMPLETED", owner: "u1" }, "u1", true, false)).toBe(false)
    expect(canRequest(a, null, false, false)).toBe(false)
  })
  it("shows the decision buttons to managers, and to administrators only for later extensions", () => {
    expect(canDecide(true, false, { requiresHeadOfAudit: false })).toBe(true)
    expect(canDecide(true, false, { requiresHeadOfAudit: true })).toBe(false)
    expect(canDecide(true, true, { requiresHeadOfAudit: true })).toBe(true)
    expect(canDecide(false, false, { requiresHeadOfAudit: false })).toBe(false)
  })
  it("knows who asked", () => {
    expect(isRequester({ requestedBy: "u1" }, "u1")).toBe(true)
    expect(isRequester({ requestedBy: "u1" }, null)).toBe(false)
  })
  it("describes an extended action", () => {
    expect(extendedLabel(0, "2026-12-10", "2027-01-15")).toBe("")
    expect(extendedLabel(1, "2026-12-10", "2027-01-15")).toBe("Extended once (first due 2026-12-10)")
    expect(extendedLabel(2, "2026-12-10", "2027-02-01")).toBe("Extended 2 times (first due 2026-12-10)")
  })
})
