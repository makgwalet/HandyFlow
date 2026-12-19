import { describe, expect, it } from "vitest"
import { AMOUNT_MAX, feeProblem, feeRequest, feesLine, moveProblem, moveRequest, nextMoves, statusLabel } from "./fees.logic"

const today = "2026-12-19"
const ok = { clientId: "c1", policyId: "", feeTypeId: "t1", amount: "250", chargedOn: "2026-12-10", reference: "", note: "" }

describe("checking a fee", () => {
  it("accepts a good one", () => {
    expect(feeProblem(ok, today, true)).toBeNull()
    expect(feeProblem({ ...ok, chargedOn: today, amount: "0.01" }, today, true)).toBeNull()
  })
  it("needs a client and a fee type only when adding", () => {
    expect(feeProblem({ ...ok, clientId: "" }, today, true)).toBe("Choose the client")
    expect(feeProblem({ ...ok, clientId: "" }, today, false)).toBeNull()
    expect(feeProblem({ ...ok, feeTypeId: "" }, today, true)).toBe("Choose a fee type")
    expect(feeProblem({ ...ok, feeTypeId: "" }, today, false)).toBeNull()
  })
  it("needs a positive amount within the limit", () => {
    for (const a of ["", " ", "0", "-5", "abc"]) expect(feeProblem({ ...ok, amount: a }, today, true)).toBe("Enter the fee amount")
    expect(feeProblem({ ...ok, amount: String(AMOUNT_MAX) }, today, true)).toBeNull()
    expect(feeProblem({ ...ok, amount: String(AMOUNT_MAX + 1) }, today, true)).toBe("The fee amount is too large")
  })
  it("needs a date that is not in the future", () => {
    expect(feeProblem({ ...ok, chargedOn: "" }, today, true)).toBe("Enter the date the fee was charged")
    expect(feeProblem({ ...ok, chargedOn: "2026-12-20" }, today, true)).toBe("The date charged cannot be in the future")
  })
  it("limits the reference and note and refuses identity numbers", () => {
    expect(feeProblem({ ...ok, reference: "r".repeat(61) }, today, true)).toBe("The reference is too long")
    expect(feeProblem({ ...ok, note: "n".repeat(501) }, today, true)).toBe("The note is too long")
    expect(feeProblem({ ...ok, note: "n".repeat(500) }, today, true)).toBeNull()
    expect(feeProblem({ ...ok, note: "8001015009087" }, today, true)).toBe("Do not put identity numbers on a fee")
    expect(feeProblem({ ...ok, reference: "800101 5009 087" }, today, true)).toBe("Do not put identity numbers on a fee")
    expect(feeProblem({ ...ok, note: "call 0123456789" }, today, true)).toBeNull()
  })
})

describe("the request", () => {
  it("sends the amount as a number and blanks as null", () => {
    expect(feeRequest({ ...ok, amount: "250.50", reference: " R1 " })).toEqual({ clientId: "c1", policyId: null, feeTypeId: "t1", amount: 250.5, chargedOn: "2026-12-10", reference: "R1", note: null })
    expect(feeRequest({ ...ok, policyId: "p1" }).policyId).toBe("p1")
  })
})

describe("moving a fee", () => {
  it("offers paid and waived only while charged", () => {
    expect(nextMoves("CHARGED").map(m => m.to)).toEqual(["PAID", "WAIVED"])
    expect(nextMoves("PAID")).toEqual([])
    expect(nextMoves("WAIVED")).toEqual([])
  })
  it("needs a sensible payment date", () => {
    expect(moveProblem("PAID", "", "", "2026-12-10", today)).toBe("Enter the date it was paid")
    expect(moveProblem("PAID", "2026-12-20", "", "2026-12-10", today)).toBe("The date paid cannot be in the future")
    expect(moveProblem("PAID", "2026-12-09", "", "2026-12-10", today)).toBe("The date paid cannot be before the date charged")
    expect(moveProblem("PAID", "2026-12-10", "", "2026-12-10", today)).toBeNull()
    expect(moveProblem("PAID", today, "", "2026-12-10", today)).toBeNull()
  })
  it("needs a reason to waive", () => {
    expect(moveProblem("WAIVED", "", "ab", "2026-12-10", today)).toBe("Say why in a few words")
    expect(moveProblem("WAIVED", "", "x".repeat(501), "2026-12-10", today)).toBe("The reason is too long")
    expect(moveProblem("WAIVED", "", "8001015009087", "2026-12-10", today)).toBe("Do not put identity numbers in a reason")
    expect(moveProblem("WAIVED", "", "Goodwill", "2026-12-10", today)).toBeNull()
  })
  it("sends only what the move needs", () => {
    expect(moveRequest("PAID", "2026-12-12", "ignored")).toEqual({ status: "PAID", paidOn: "2026-12-12", reason: null })
    expect(moveRequest("WAIVED", "2026-12-12", " Goodwill ")).toEqual({ status: "WAIVED", paidOn: null, reason: "Goodwill" })
  })
})

describe("wording", () => {
  it("labels statuses", () => {
    expect(statusLabel("CHARGED")).toBe("Charged")
    expect(statusLabel("WAIVED")).toBe("Waived")
    expect(statusLabel("X")).toBe("X")
  })
  it("sums only fees still charged", () => {
    expect(feesLine([])).toBe("No fees to show.")
    expect(feesLine([{ status: "PAID", amount: 5 }])).toBe("Every fee here is paid or waived.")
    expect(feesLine([{ status: "CHARGED", amount: 100.5 }])).toBe("1 fee still charged, 100.50 in total.")
    expect(feesLine([{ status: "CHARGED", amount: 100 }, { status: "CHARGED", amount: 50 }, { status: "WAIVED", amount: 9 }])).toBe("2 fees still charged, 150.00 in total.")
  })
})
