// Pure helpers for the legal handover panel.

export const STATUS_LABEL: Record<string, string> = {
  DRAFT: "Draft", IN_REVIEW: "In review", APPROVED: "Approved, ready to transfer", TRANSFERRED: "Transferred to Legal", CANCELLED: "Cancelled",
}
export const AGREEMENT_LABEL: Record<string, string> = {
  NCA_CREDIT_AGREEMENT: "Credit agreement under the National Credit Act", OTHER_COMMERCIAL: "Other commercial debt", UNKNOWN: "Not sure yet",
}

export const isOpenHandover = (status: string) => status === "DRAFT" || status === "IN_REVIEW" || status === "APPROVED"

export type HandoverAction = "prescription" | "readiness" | "submit" | "approve" | "return" | "transfer" | "cancel"

/** Which buttons to show. Preparing and cancelling need manage; approving, returning and transferring are supervisor-only. */
export function availableActions(status: string, canManage: boolean, canAdmin: boolean): HandoverAction[] {
  const out: HandoverAction[] = []
  if (status === "DRAFT" && canManage) out.push("prescription", "readiness", "submit")
  if (status === "IN_REVIEW" && canAdmin) out.push("approve", "return")
  if (status === "APPROVED" && canAdmin) out.push("transfer", "return")
  if (isOpenHandover(status) && canManage) out.push("cancel")
  return out
}

export const reasonProblem = (reason: string) => reason.trim() ? null : "Give a reason."
export const noteProblem = (note: string) => note.trim() ? null : "Record what you reviewed and what you concluded."

export const draftProblem = (agreementType: string) => agreementType ? null : "Choose the type of agreement."

export function summariseFindings(findings: { severity: string }[]): { blocking: number; warnings: number; ready: boolean } {
  const blocking = findings.filter(f => f.severity === "BLOCKING").length
  const warnings = findings.filter(f => f.severity === "WARNING").length
  return { blocking, warnings, ready: blocking === 0 }
}
