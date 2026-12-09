// Pure helpers for two-person write-offs.

export interface WriteOffRequest { id: string; caseId: string; status: "PENDING" | "APPROVED" | "REJECTED" | "CANCELLED"; amount: number; reason: string; requestedBy: string | null; requestedAt: string; decidedBy: string | null; decidedAt: string | null; decisionNote: string | null }

export const STATUS_LABEL: Record<string, string> = { PENDING: "Waiting for a decision", APPROVED: "Approved and written off", REJECTED: "Declined", CANCELLED: "Cancelled" }
export const MIN_REASON = 5

/** Null when the request can be sent. */
export function requestProblem(amount: string, reason: string, outstanding: number | null): string | null {
  const n = Number(amount)
  if (!(n > 0)) return "Enter the amount to write off (more than zero)."
  if (outstanding != null && n > outstanding) return "The write-off cannot be more than the amount outstanding."
  if (reason.trim().length < MIN_REASON) return `Give a reason of at least ${MIN_REASON} characters.`
  return null
}

export const declineProblem = (note: string) => (note.trim().length < MIN_REASON ? `Give a reason for declining (at least ${MIN_REASON} characters).` : null)

/** Only a waiting request can be decided. */
export const canDecide = (r: Pick<WriteOffRequest, "status">, isAdmin: boolean) => isAdmin && r.status === "PENDING"

/** Only the person who asked can withdraw a waiting request. */
export const canCancel = (r: Pick<WriteOffRequest, "status" | "requestedBy">, userId: string | null | undefined) => r.status === "PENDING" && !!userId && r.requestedBy === userId

export interface PendingWriteOff { id: string; caseId: string; caseNumber: string; debtorName: string; outstanding: number; amount: number; reason: string; requestedBy: string | null; requestedAt: string }

/** Whole days a request has been waiting. */
export function daysWaiting(requestedAt: string, now: Date): number {
  const t = Date.parse(requestedAt)
  return Number.isNaN(t) ? 0 : Math.max(0, Math.floor((now.getTime() - t) / 86400000))
}
