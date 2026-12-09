import { describe, it, expect } from "vitest"
import { requestProblem, approveProblem, isOwn, waitingFor, hasWaiting } from "./refund.logic"

describe("refund.logic", () => {
  it("accepts a refund within the overpaid amount", () => expect(requestProblem("50", 80, "Debtor paid twice")).toBeNull())
  it("refuses blank, zero and negative amounts", () => { for (const v of ["", "0", "-1"]) expect(requestProblem(v, 80, "Debtor paid twice")).toMatch(/more than zero/) })
  it("refuses more than overpaid", () => expect(requestProblem("90", 80, "Debtor paid twice")).toMatch(/more than the overpaid/))
  it("needs a reason", () => expect(requestProblem("50", 80, " no ")).toMatch(/reason/))
  it("needs a bank reference to approve", () => expect(approveProblem(" ", false, "")).toMatch(/reference/))
  it("needs a reason to approve your own request", () => {
    expect(approveProblem("EFT-1", true, "")).toMatch(/your own/)
    expect(approveProblem("EFT-1", true, "only user")).toBeNull()
    expect(approveProblem("EFT-1", false, "")).toBeNull()
  })
  it("knows whose request it is", () => { expect(isOwn({ requestedBy: "u1" }, "u1")).toBe(true); expect(isOwn({ requestedBy: "u1" }, "u2")).toBe(false); expect(isOwn({ requestedBy: null }, null)).toBe(false) })
  it("lists only waiting requests for the client", () => {
    const rows: any[] = [{ id: "1", clientId: "c1", status: "PENDING" }, { id: "2", clientId: "c1", status: "APPROVED" }, { id: "3", clientId: "c2", status: "PENDING" }]
    expect(waitingFor(rows, "c1").map(r => r.id)).toEqual(["1"])
    expect(hasWaiting(rows)).toBe(true)
    expect(hasWaiting([{ status: "REJECTED" }])).toBe(false)
  })
})
