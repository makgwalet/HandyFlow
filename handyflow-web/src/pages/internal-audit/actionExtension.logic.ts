// Asking to move an action's due date: the checks the server applies, and who may do what. The server decides; this avoids failed round trips.

export const MIN_REASON = 10, MAX_REASON = 500, HEAD_OF_AUDIT_FROM = 2

export interface ExtensionRow {
  id: string; actionPlanId: string; actionDescription: string; requestedBy: string | null; requestedAt: string
  fromDueDate: string; requestedDueDate: string; reason: string; status: string; requiresHeadOfAudit: boolean
  decidedBy: string | null; decidedAt: string | null; decisionNote: string | null; separationWaived: boolean
}

/** Dates are ISO yyyy-mm-dd, so plain string comparison orders them. */
export function requestProblem(currentDue: string, requestedDue: string, reason: string, today: string): string | null {
  if (!requestedDue) return "Give the new due date."
  if (requestedDue <= currentDue) return `The new due date must be later than ${currentDue}.`
  if (requestedDue <= today) return "The new due date must be in the future."
  const n = reason.trim().length
  if (n < MIN_REASON || n > MAX_REASON) return `The reason must be ${MIN_REASON} to ${MAX_REASON} characters.`
  return null
}

export const needsHeadOfAudit = (extensionsApproved: number) => extensionsApproved >= HEAD_OF_AUDIT_FROM

/** An extension can be asked for while the action is still to do, nothing is waiting, and the person owns the action or manages audit. */
export function canRequest(a: { status: string; owner: string | null }, myId: string | null, canManage: boolean, hasPending: boolean): boolean {
  return a.status === "OPEN" && !hasPending && (canManage || (!!myId && a.owner === myId))
}

/** Whether to show Approve and Reject. The server still refuses the requester and owner unless an administrator gives a reason. */
export function canDecide(canManage: boolean, canAdmin: boolean, e: Pick<ExtensionRow, "requiresHeadOfAudit">): boolean {
  return canManage && (!e.requiresHeadOfAudit || canAdmin)
}

export const isRequester = (e: Pick<ExtensionRow, "requestedBy">, myId: string | null) => !!myId && e.requestedBy === myId

export function extendedLabel(count: number, originalDueDate?: string | null, dueDate?: string): string {
  if (!count) return ""
  const times = count === 1 ? "once" : `${count} times`
  return originalDueDate && originalDueDate !== dueDate ? `Extended ${times} (first due ${originalDueDate})` : `Extended ${times}`
}
