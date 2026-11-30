// src/pages/invoicing/voidInvoice.logic.ts
//
// Voiding an invoice: what the screen decides without asking the server (the server checks every one of these again).
export const MIN_VOID_REASON = 3
export const MAX_VOID_REASON = 500
const VOIDABLE = ["DRAFT", "ISSUED", "OVERDUE"]

/** Whether to offer "Void invoice". Anything already paid, credited or written off is corrected with a credit note instead. */
export function canOfferVoid(inv: { status: string; amountPaid?: number | null; creditedAmount?: number | null }): boolean {
  return VOIDABLE.includes(inv.status) && !(inv.amountPaid && inv.amountPaid > 0) && !(inv.creditedAmount && inv.creditedAmount > 0)
}

export function voidReasonError(reason: string): string | null {
  const r = reason.replace(/\s+/g, " ").trim()
  if (r.length < MIN_VOID_REASON) return "Say why this invoice is being voided."
  if (r.length > MAX_VOID_REASON) return `Keep the reason under ${MAX_VOID_REASON} characters.`
  return null
}

export const voidWarning = (status: string) => status === "DRAFT"
  ? "The draft keeps its number and is marked void. Nothing is posted to the ledger."
  : "The invoice keeps its number and is marked void, and the ledger entry made when it was issued is reversed. This cannot be undone: to bill the customer again, create a new invoice."

/** The line shown on a voided invoice: when and why. */
export function voidedBanner(inv: { status: string; voidedAt?: string | null; voidReason?: string | null }, fmt: (d: string) => string): string | null {
  if (inv.status !== "CANCELLED") return null
  const when = inv.voidedAt ? ` on ${fmt(inv.voidedAt)}` : ""
  return inv.voidReason ? `This invoice was voided${when}: ${inv.voidReason}` : `This invoice was voided${when}.`
}
