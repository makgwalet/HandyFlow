import { describe, expect, it } from "vitest"
import { endorsementProblem, endorsementRequest, labelOf, moveProblem, moveRequest, nextMoves, premiumNote, STATUSES } from "./endorsements.logic"

const ok = { policyId: "p1", endorsementType: "ADD_ASSET", effectiveDate: "2026-12-20", description: "Add the second vehicle", premiumChange: "" }

describe("checking an endorsement", () => {
  it("accepts a good one", () => expect(endorsementProblem(ok, true)).toBeNull())
  it("needs a policy only when adding", () => {
    expect(endorsementProblem({ ...ok, policyId: "" }, true)).toBe("Choose the policy")
    expect(endorsementProblem({ ...ok, policyId: "" }, false)).toBeNull()
  })
  it("needs a known type and a date", () => {
    expect(endorsementProblem({ ...ok, endorsementType: "SWAP" }, true)).toBe("Choose what kind of change this is")
    expect(endorsementProblem({ ...ok, effectiveDate: "" }, true)).toBe("Enter the date the change takes effect")
  })
  it("needs a real description, not too long, no identity number", () => {
    expect(endorsementProblem({ ...ok, description: "ab" }, true)).toBe("Describe the change in a few words")
    expect(endorsementProblem({ ...ok, description: "x".repeat(1001) }, true)).toBe("The description is too long")
    expect(endorsementProblem({ ...ok, description: "x".repeat(1000) }, true)).toBeNull()
    expect(endorsementProblem({ ...ok, description: "id 8001015009087" }, true)).toBe("Do not put identity numbers in a description")
  })
  it("accepts a negative premium change and refuses text", () => {
    expect(endorsementProblem({ ...ok, premiumChange: "-120.50" }, true)).toBeNull()
    expect(endorsementProblem({ ...ok, premiumChange: "abc" }, true)).toBe("Enter a premium change as a number")
    expect(endorsementProblem({ ...ok, premiumChange: "2000000000" }, true)).toBe("Enter a premium change as a number")
    expect(endorsementProblem({ ...ok, premiumChange: "-2000000000" }, true)).toBe("Enter a premium change as a number")
  })
  it("sends a trimmed description and null for no premium", () => {
    expect(endorsementRequest({ ...ok, description: "  Add it  " })).toEqual({ policyId: "p1", endorsementType: "ADD_ASSET", effectiveDate: "2026-12-20", description: "Add it", premiumChange: null })
    expect(endorsementRequest({ ...ok, premiumChange: "-5" }).premiumChange).toBe(-5)
  })
})

describe("next moves", () => {
  it("goes requested to sent or declined", () => expect(nextMoves("REQUESTED").map(m => m.to)).toEqual(["SUBMITTED", "DECLINED"]))
  it("goes sent to confirmed (needs a reference) or declined (needs a reason)", () => {
    expect(nextMoves("SUBMITTED")).toEqual([{ to: "CONFIRMED", label: "Confirmed", needs: "reference" }, { to: "DECLINED", label: "Decline", needs: "reason" }])
  })
  it("offers nothing once final", () => {
    expect(nextMoves("CONFIRMED")).toEqual([])
    expect(nextMoves("DECLINED")).toEqual([])
  })
})

describe("move text", () => {
  it("needs a reference of 3 to 60 characters", () => {
    expect(moveProblem("reference", "ab")).toBe("Enter the insurer's reference for this change")
    expect(moveProblem("reference", "r".repeat(61))).toBe("Enter the insurer's reference for this change")
    expect(moveProblem("reference", "END-1")).toBeNull()
  })
  it("needs a reason", () => {
    expect(moveProblem("reason", "no")).toBe("Say why in a few words")
    expect(moveProblem("reason", "x".repeat(501))).toBe("The reason is too long")
    expect(moveProblem("reason", "id 8001015009087")).toBe("Do not put identity numbers in a reason")
    expect(moveProblem("reason", "Insurer refused")).toBeNull()
  })
  it("needs nothing for a plain move", () => expect(moveProblem(null, "")).toBeNull())
  it("puts the text in the right field", () => {
    expect(moveRequest("CONFIRMED", "reference", " END-1 ")).toEqual({ status: "CONFIRMED", insurerReference: "END-1", reason: null })
    expect(moveRequest("DECLINED", "reason", " Refused ")).toEqual({ status: "DECLINED", insurerReference: null, reason: "Refused" })
    expect(moveRequest("SUBMITTED", null, "")).toEqual({ status: "SUBMITTED", insurerReference: null, reason: null })
  })
})

describe("premium note", () => {
  it("signs the amount", () => {
    expect(premiumNote(null)).toBe("")
    expect(premiumNote(0)).toContain("R 0")
    expect(premiumNote(120)).toMatch(/^\+R /)
    expect(premiumNote(-50)).toMatch(/^−R /)
  })
  it("labels statuses", () => expect(labelOf(STATUSES, "SUBMITTED")).toBe("Sent to insurer"))
})
