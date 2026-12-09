import { describe, it, expect } from "vitest"
import { requestProblem, declineProblem, canDecide, canCancel, daysWaiting } from "./writeoff.logic"

describe("write-off logic", () => {
  it("accepts a good request", () => { expect(requestProblem("400", "Debtor untraceable", 1000)).toBeNull() })
  it("refuses a missing, zero or too large amount", () => {
    expect(requestProblem("", "Debtor untraceable", 1000)).toMatch(/more than zero/)
    expect(requestProblem("0", "Debtor untraceable", 1000)).toMatch(/more than zero/)
    expect(requestProblem("1000.01", "Debtor untraceable", 1000)).toMatch(/more than the amount outstanding/)
  })
  it("needs a reason", () => { expect(requestProblem("10", "  ab ", 1000)).toMatch(/reason/) })
  it("needs a reason to decline", () => { expect(declineProblem("no")).toMatch(/reason/); expect(declineProblem("Debtor has paid")).toBeNull() })
  it("only supervisors decide waiting requests", () => {
    expect(canDecide({ status: "PENDING" }, true)).toBe(true)
    expect(canDecide({ status: "PENDING" }, false)).toBe(false)
    expect(canDecide({ status: "APPROVED" }, true)).toBe(false)
  })

  it("lets only the requester cancel a waiting request", () => {
    expect(canCancel({ status: "PENDING", requestedBy: "u1" }, "u1")).toBe(true)
    expect(canCancel({ status: "PENDING", requestedBy: "u1" }, "u2")).toBe(false)
    expect(canCancel({ status: "APPROVED", requestedBy: "u1" }, "u1")).toBe(false)
    expect(canCancel({ status: "PENDING", requestedBy: null }, null)).toBe(false)
  })
  it("counts whole days waiting", () => {
    expect(daysWaiting("2026-12-01T08:00:00Z", new Date("2026-12-09T07:00:00Z"))).toBe(7)
    expect(daysWaiting("junk", new Date())).toBe(0)
  })
})
