// Pure helpers for settlement offers (a debtor pays less than the balance in full and final settlement).

export interface SettlementOffer {
  id: string; caseId: string; status: "PENDING" | "APPROVED" | "REJECTED" | "CANCELLED" | "CLOSED"
  outstandingAtOffer: number; offeredAmount: number; discountAmount: number; discountPercent: number
  validUntil: string; reason: string; requestedBy: string | null; requestedAt: string
  decidedBy: string | null; decidedAt: string | null; decisionNote: string | null
  progress: "WAITING" | "OPEN" | "MET" | "EXPIRED" | null; paidSinceApproval: number; stillToPay: number
}
export interface PendingSettlement { offer: SettlementOffer; caseNumber: string; debtorName: string }

export const STATUS_LABEL: Record<string, string> = { PENDING: "Waiting for a decision", APPROVED: "Approved", REJECTED: "Declined", CANCELLED: "Cancelled", CLOSED: "Closed" }
export const PROGRESS_LABEL: Record<string, string> = { WAITING: "Waiting for approval", OPEN: "Open: payment still due", MET: "Paid in full", EXPIRED: "Expired before it was paid" }
export const MIN_REASON = 5
export const MAX_DAYS_VALID = 365

/** Null when the offer can be sent. Mirrors the server rules; the server decides. */
export function requestProblem(offered: string, validUntil: string, reason: string, outstanding: number | null, today: string): string | null {
  const n = Number(offered)
  if (!(n > 0)) return "Enter the amount the debtor will pay (more than zero)."
  if (outstanding != null && n >= outstanding) return "The offer must be less than the amount outstanding."
  if (!validUntil) return "Choose the date the offer is open until."
  if (validUntil < today) return "The date cannot be in the past."
  if (daysBetween(today, validUntil) > MAX_DAYS_VALID) return `The offer cannot stay open more than ${MAX_DAYS_VALID} days.`
  if (reason.trim().length < MIN_REASON) return `Give a reason of at least ${MIN_REASON} characters.`
  return null
}

export const declineProblem = (note: string) => (note.trim().length < MIN_REASON ? `Give a reason for declining (at least ${MIN_REASON} characters).` : null)

/** Whole days from one yyyy-mm-dd date to another. */
export function daysBetween(from: string, to: string): number {
  const a = Date.parse(from), b = Date.parse(to)
  return Number.isNaN(a) || Number.isNaN(b) ? 0 : Math.round((b - a) / 86400000)
}

export const percentLabel = (p: number) => `${Number(p).toFixed(1)}% off`

/** Only the person who made a waiting offer can withdraw it. */
export const canCancel = (o: Pick<SettlementOffer, "status" | "requestedBy">, userId: string | null | undefined) => o.status === "PENDING" && !!userId && o.requestedBy === userId

/** A live offer blocks a new one on the same case. */
export const hasLiveOffer = (offers: Pick<SettlementOffer, "status">[]) => offers.some(o => o.status === "PENDING" || o.status === "APPROVED")

/** An approved offer can be closed by a supervisor once it is paid, expired, or no longer wanted. */
export const canClose = (o: Pick<SettlementOffer, "status">, isAdmin: boolean) => isAdmin && o.status === "APPROVED"
