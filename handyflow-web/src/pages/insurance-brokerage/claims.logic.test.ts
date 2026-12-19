import { describe, expect, it } from "vitest"
import { claimLine, claimProblem, claimRequest, moveProblem, moveRequest, nextMoves, statusLabel } from "./claims.logic"

const today = "2026-12-19"
const ok = { policyId: "p1", incidentDate: "2026-12-10", description: "Rear-ended at a robot", amountClaimed: "" }

describe("checking a claim", () => {
  it("accepts a good one, with or without an amount", () => {
    expect(claimProblem(ok, today, true)).toBeNull()
    expect(claimProblem({ ...ok, amountClaimed: "4500.50" }, today, true)).toBeNull()
    expect(claimProblem({ ...ok, incidentDate: today }, today, true)).toBeNull()
  })
  it("needs a policy only when adding", () => {
    expect(claimProblem({ ...ok, policyId: "" }, today, true)).toBe("Choose the policy")
    expect(claimProblem({ ...ok, policyId: "" }, today, false)).toBeNull()
  })
  it("needs a date that is not in the future", () => {
    expect(claimProblem({ ...ok, incidentDate: "" }, today, true)).toBe("Enter the date it happened")
    expect(claimProblem({ ...ok, incidentDate: "2026-12-20" }, today, true)).toBe("The date it happened cannot be in the future")
  })
  it("needs a description, not too long, no identity number", () => {
    expect(claimProblem({ ...ok, description: "ab" }, today, true)).toBe("Describe what happened in a few words")
    expect(claimProblem({ ...ok, description: "x".repeat(1001) }, today, true)).toBe("The description is too long")
    expect(claimProblem({ ...ok, description: "x".repeat(1000) }, today, true)).toBeNull()
    expect(claimProblem({ ...ok, description: "id 8001015009087" }, today, true)).toBe("Do not put identity numbers in a description")
  })
  it("limits the amount", () => {
    expect(claimProblem({ ...ok, amountClaimed: "-1" }, today, true)).toBe("Enter an amount of zero or more")
    expect(claimProblem({ ...ok, amountClaimed: "abc" }, today, true)).toBe("Enter an amount of zero or more")
    expect(claimProblem({ ...ok, amountClaimed: "10000000001" }, today, true)).toBe("Enter an amount of zero or more")
    expect(claimProblem({ ...ok, amountClaimed: "10000000000" }, today, true)).toBeNull()
    expect(claimProblem({ ...ok, amountClaimed: "0" }, today, true)).toBeNull()
  })
  it("sends a trimmed description and null for no amount", () => {
    expect(claimRequest({ ...ok, description: "  Hit  " })).toEqual({ policyId: "p1", incidentDate: "2026-12-10", description: "Hit", amountClaimed: null })
    expect(claimRequest({ ...ok, amountClaimed: "100" }).amountClaimed).toBe(100)
  })
})

describe("next moves", () => {
  it("follows the order", () => {
    expect(nextMoves("REPORTED").map(m => m.to)).toEqual(["SENT", "CLOSED"])
    expect(nextMoves("SENT").map(m => m.to)).toEqual(["ASSESSMENT", "SETTLED", "REJECTED", "CLOSED"])
    expect(nextMoves("ASSESSMENT").map(m => m.to)).toEqual(["SETTLED", "REJECTED", "CLOSED"])
  })
  it("asks for an amount when settling and a note when rejecting or withdrawing", () => {
    expect(nextMoves("SENT").find(m => m.to === "SETTLED")?.needs).toBe("amount")
    expect(nextMoves("SENT").find(m => m.to === "REJECTED")?.needs).toBe("note")
    expect(nextMoves("REPORTED").find(m => m.to === "CLOSED")?.needs).toBe("note")
  })
  it("closes a settled or rejected claim without a note", () => {
    expect(nextMoves("SETTLED")).toEqual([{ to: "CLOSED", label: "Close", needs: null }])
    expect(nextMoves("REJECTED")).toEqual([{ to: "CLOSED", label: "Close", needs: null }])
  })
  it("offers nothing once closed", () => expect(nextMoves("CLOSED")).toEqual([]))
})

describe("move text", () => {
  const blank = { reference: "", amount: "", note: "" }
  it("needs an amount when settling", () => {
    expect(moveProblem("amount", blank)).toBe("Enter the amount settled")
    expect(moveProblem("amount", { ...blank, amount: "-1" })).toBe("Enter the amount settled")
    expect(moveProblem("amount", { ...blank, amount: "0" })).toBeNull()
    expect(moveProblem("amount", { ...blank, amount: "4200" })).toBeNull()
    expect(moveProblem("amount", { ...blank, amount: "10000000001" })).toBe("Enter the amount settled")
    expect(moveProblem("amount", { ...blank, amount: "10000000000" })).toBeNull()
  })
  it("needs a note when asked", () => {
    expect(moveProblem("note", { ...blank, note: "no" })).toBe("Say why in a few words")
    expect(moveProblem("note", { ...blank, note: "Outside cover" })).toBeNull()
  })
  it("limits the note and the reference and refuses an identity number", () => {
    expect(moveProblem(null, { ...blank, note: "x".repeat(501) })).toBe("The note is too long")
    expect(moveProblem(null, { ...blank, reference: "r".repeat(61) })).toBe("The insurer's reference is too long")
    expect(moveProblem(null, { ...blank, reference: "r".repeat(60) })).toBeNull()
    expect(moveProblem(null, { ...blank, note: "id 8001015009087" })).toBe("Do not put identity numbers in a note")
  })
  it("builds the request", () => {
    expect(moveRequest("SETTLED", "amount", { reference: " C-1 ", amount: "4200", note: "" })).toEqual({ status: "SETTLED", insurerReference: "C-1", amountSettled: 4200, note: null })
    expect(moveRequest("SENT", null, blank)).toEqual({ status: "SENT", insurerReference: null, amountSettled: null, note: null })
    expect(moveRequest("REJECTED", "note", { ...blank, note: " No cover " }).note).toBe("No cover")
  })
})

describe("wording", () => {
  it("counts open claims", () => {
    expect(claimLine([])).toBe("No claims to show.")
    expect(claimLine([{ status: "CLOSED" }])).toBe("Every claim here is closed.")
    expect(claimLine([{ status: "SENT" }, { status: "CLOSED" }])).toBe("1 claim is still open.")
    expect(claimLine([{ status: "SENT" }, { status: "REPORTED" }])).toBe("2 claims are still open.")
  })
  it("labels statuses", () => expect(statusLabel("ASSESSMENT")).toBe("In assessment"))
})
