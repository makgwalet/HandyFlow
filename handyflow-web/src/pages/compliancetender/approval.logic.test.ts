import { describe, expect, it } from "vitest"
import type { ApprovalStep } from "./approval.api"
import { applicableSteps, canApprove, canDecide, doneCount, rejectProblem, stateLabel } from "./approval.logic"

const step = (over: Partial<ApprovalStep> = {}): ApprovalStep => ({
  stage: "PRICING", label: "Pricing approval", role: "Commercial Manager", authority: "COMPLIANCE_PRICING_APPROVE", applicable: true, state: "NONE",
  approvalId: null, decidedBy: null, decidedAt: null, note: null, invalidatedReason: null, history: [], ...over,
})

describe("approval logic", () => {
  it("says each state in plain words", () => {
    expect(stateLabel("NONE")).toBe("Not yet approved")
    expect(stateLabel("APPROVED")).toBe("Approved")
    expect(stateLabel("REJECTED")).toBe("Rejected")
    expect(stateLabel("INVALIDATED")).toBe("Needs approving again")
  })

  it("offers a step only to someone holding its own role, while preparing", () => {
    expect(canDecide(step(), ["COMPLIANCE_PRICING_APPROVE"], true)).toBe(true)
    expect(canDecide(step(), ["COMPLIANCE_TECHNICAL_REVIEW"], true)).toBe(false)
    expect(canDecide(step(), ["COMPLIANCE_ADMIN", "COMPLIANCE_MANAGE"], true)).toBe(false)
    expect(canDecide(step(), ["COMPLIANCE_PRICING_APPROVE"], false)).toBe(false)
  })

  it("does not offer a step that does not apply to the tender", () => {
    expect(canDecide(step({ applicable: false }), ["COMPLIANCE_PRICING_APPROVE"], true)).toBe(false)
  })

  it("does not offer Approve for a step that is already approved, but does after it has ended", () => {
    expect(canApprove(step({ state: "APPROVED" }), ["COMPLIANCE_PRICING_APPROVE"], true)).toBe(false)
    expect(canApprove(step({ state: "INVALIDATED" }), ["COMPLIANCE_PRICING_APPROVE"], true)).toBe(true)
    expect(canApprove(step({ state: "REJECTED" }), ["COMPLIANCE_PRICING_APPROVE"], true)).toBe(true)
  })

  it("asks for a reason of at least ten characters to reject", () => {
    expect(rejectProblem("short")).not.toBeNull()
    expect(rejectProblem("   too short  ")).not.toBeNull()
    expect(rejectProblem("Traffic plan is missing")).toBeNull()
  })

  it("counts only the steps that apply", () => {
    const steps = [step({ state: "APPROVED" }), step({ stage: "TECHNICAL_REVIEW", state: "NONE" }), step({ stage: "X", applicable: false })]
    expect(applicableSteps(steps)).toHaveLength(2)
    expect(doneCount(steps)).toBe("1 of 2 approved")
  })
})
