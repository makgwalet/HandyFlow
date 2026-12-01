// src/pages/compliancetender/approval.logic.ts
//
// What the approvals card shows and who is offered which button. The server decides every approval (role, independence, what the approval covers);
// this only avoids offering a button that would be refused, and says each step's state in plain words.
import type { ApprovalState, ApprovalStep } from "./approval.api"

export const MIN_REASON = 10

export const stateLabel = (s: ApprovalState): string =>
  s === "APPROVED" ? "Approved" : s === "REJECTED" ? "Rejected" : s === "INVALIDATED" ? "Needs approving again" : "Not yet approved"

/** A step is offered to someone who holds its role, while the tender is being prepared, and only when it applies to this tender. */
export function canDecide(step: ApprovalStep, authorities: readonly string[], preparing: boolean): boolean {
  return step.applicable && preparing && authorities.includes(step.authority)
}

/** Approve is not offered for a step that is already approved as it stands. Reject is offered whenever the person may decide. */
export const canApprove = (step: ApprovalStep, authorities: readonly string[], preparing: boolean): boolean =>
  canDecide(step, authorities, preparing) && step.state !== "APPROVED"

export function rejectProblem(reason: string): string | null {
  return reason.trim().length >= MIN_REASON ? null : `Give a reason of at least ${MIN_REASON} characters.`
}

/** The steps that apply to this tender, in order. */
export const applicableSteps = (steps: ApprovalStep[]): ApprovalStep[] => steps.filter(s => s.applicable)

export const doneCount = (steps: ApprovalStep[]): string => {
  const list = applicableSteps(steps)
  return `${list.filter(s => s.state === "APPROVED").length} of ${list.length} approved`
}
