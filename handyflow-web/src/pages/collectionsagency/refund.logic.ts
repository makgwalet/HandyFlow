// Pure helpers for refunding an overpayment to the debtor.
export interface RefundRequest {
  id: string; clientId: string; debtorAccountId: string; status: "PENDING" | "APPROVED" | "REJECTED" | "CANCELLED"
  amount: number; reason: string; requestedBy: string | null; requestedAt: string; decidedBy: string | null; decidedAt: string | null
  decisionNote: string | null; paymentReference: string | null; transactionId: string | null
}
export const MIN_REASON = 5
export const STATUS_LABEL: Record<string, string> = { PENDING: "Waiting for approval", APPROVED: "Refunded", REJECTED: "Declined", CANCELLED: "Withdrawn" }

/** Null when the request can be sent. The server decides; this mirrors its rules. */
export function requestProblem(amount: string, overpaid: number, reason: string): string | null {
  const n = Number(amount)
  if (!(n > 0)) return "Enter the amount to refund (more than zero)."
  if (n > overpaid) return "The refund cannot be more than the overpaid amount."
  if (reason.trim().length < MIN_REASON) return `Give a reason of at least ${MIN_REASON} characters.`
  return null
}

/** Null when the request can be approved by this person. */
export function approveProblem(paymentReference: string, sameUser: boolean, selfReason: string): string | null {
  if (!paymentReference.trim()) return "Enter the bank payment reference."
  if (sameUser && !selfReason.trim()) return "You asked for this refund. Give a reason to approve your own request."
  return null
}

export const isOwn = (r: Pick<RefundRequest, "requestedBy">, userId: string | null | undefined) => !!userId && r.requestedBy === userId
export const waitingFor = (rows: RefundRequest[], clientId: string) => rows.filter(r => r.status === "PENDING" && r.clientId === clientId)
export const hasWaiting = (rows: Pick<RefundRequest, "status">[]) => rows.some(r => r.status === "PENDING")
