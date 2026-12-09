import { describe, it, expect } from "vitest"
import { entryProblem, revokeProblem, filterOptOuts, channelLabel, type OptOut } from "./optout.logic"

const o = (c: string, r = "asked us to stop"): OptOut => ({ id: c, contactValue: c, channel: null, reason: r, source: "STAFF", recordedByUserName: null, createdAt: "2026-12-01", revokedAt: null, revokeReason: null })

describe("optout.logic", () => {
  it("accepts an email or phone with a reason", () => {
    expect(entryProblem("ann@example.com", "asked to stop")).toBeNull()
    expect(entryProblem("082 123 4567", "asked to stop")).toBeNull()
  })
  it("rejects blank, malformed and short reasons", () => {
    expect(entryProblem("", "asked to stop")).toMatch(/Enter the email/)
    expect(entryProblem("ann@", "asked to stop")).toMatch(/email address/)
    expect(entryProblem("12345", "asked to stop")).toMatch(/phone number/)
    expect(entryProblem("ann@example.com", "no")).toMatch(/reason/)
  })
  it("needs a reason to lift", () => { expect(revokeProblem("ok")).toMatch(/Give a reason/); expect(revokeProblem("Debtor asked again")).toBeNull() })
  it("filters by contact or reason", () => {
    const l = [o("ann@example.com"), o("0821234567", "lawyer letter")]
    expect(filterOptOuts(l, "ANN")).toHaveLength(1)
    expect(filterOptOuts(l, "lawyer")).toHaveLength(1)
    expect(filterOptOuts(l, "")).toHaveLength(2)
  })
  it("labels channels", () => { expect(channelLabel(null)).toBe("All channels"); expect(channelLabel("EMAIL")).toBe("Email") })
})
