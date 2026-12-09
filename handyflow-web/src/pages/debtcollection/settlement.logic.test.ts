import { describe, it, expect } from "vitest"
import { requestProblem, declineProblem, daysBetween, canCancel, hasLiveOffer, canClose, percentLabel } from "./settlement.logic"

const T = "2026-12-09"
describe("settlement.logic", () => {
  it("accepts a sensible offer", () => expect(requestProblem("600", "2027-01-08", "agreed by phone", 1000, T)).toBeNull())
  it("refuses zero, blank and negative amounts", () => {
    for (const v of ["", "0", "-5"]) expect(requestProblem(v, "2027-01-08", "agreed by phone", 1000, T)).toMatch(/more than zero/)
  })
  it("refuses an offer at or above the balance", () => {
    expect(requestProblem("1000", "2027-01-08", "agreed by phone", 1000, T)).toMatch(/less than/)
    expect(requestProblem("1200", "2027-01-08", "agreed by phone", 1000, T)).toMatch(/less than/)
  })
  it("does not check the balance when it is unknown", () => expect(requestProblem("5000", "2027-01-08", "agreed by phone", null, T)).toBeNull())
  it("needs a date, not in the past, within a year", () => {
    expect(requestProblem("600", "", "agreed by phone", 1000, T)).toMatch(/date/)
    expect(requestProblem("600", "2026-12-01", "agreed by phone", 1000, T)).toMatch(/past/)
    expect(requestProblem("600", "2028-01-01", "agreed by phone", 1000, T)).toMatch(/365/)
    expect(requestProblem("600", T, "agreed by phone", 1000, T)).toBeNull()
  })
  it("needs a reason", () => expect(requestProblem("600", "2027-01-08", "  no ", 1000, T)).toMatch(/reason/))
  it("needs a reason to decline", () => { expect(declineProblem("no")).not.toBeNull(); expect(declineProblem("debtor can pay more")).toBeNull() })
  it("counts days", () => { expect(daysBetween("2026-12-09", "2027-01-08")).toBe(30); expect(daysBetween("x", "2027-01-08")).toBe(0) })
  it("lets only the requester cancel a waiting offer", () => {
    expect(canCancel({ status: "PENDING", requestedBy: "u1" }, "u1")).toBe(true)
    expect(canCancel({ status: "PENDING", requestedBy: "u1" }, "u2")).toBe(false)
    expect(canCancel({ status: "APPROVED", requestedBy: "u1" }, "u1")).toBe(false)
    expect(canCancel({ status: "PENDING", requestedBy: null }, null)).toBe(false)
  })
  it("sees a live offer", () => {
    expect(hasLiveOffer([{ status: "REJECTED" }, { status: "CLOSED" }])).toBe(false)
    expect(hasLiveOffer([{ status: "REJECTED" }, { status: "APPROVED" }])).toBe(true)
    expect(hasLiveOffer([{ status: "PENDING" }])).toBe(true)
  })
  it("lets only an admin close an approved offer", () => {
    expect(canClose({ status: "APPROVED" }, true)).toBe(true)
    expect(canClose({ status: "APPROVED" }, false)).toBe(false)
    expect(canClose({ status: "PENDING" }, true)).toBe(false)
  })
  it("labels the discount", () => expect(percentLabel(40)).toBe("40.0% off"))
})
