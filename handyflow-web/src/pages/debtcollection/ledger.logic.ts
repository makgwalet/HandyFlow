// Pure helpers for the recovery ledger panel.

export const ENTRY_LABEL: Record<string, string> = { PAYMENT: "Payment", REVERSAL: "Payment reversed", FEE_CHARGE: "Fee charged", FEE_WAIVER: "Fees waived" }
export const SOURCE_LABEL: Record<string, string> = { EFT: "EFT", CASH: "Cash", CARD: "Card", DEBIT_ORDER: "Debit order", GATEWAY: "Payment gateway", OTHER: "Other" }

export interface PaymentForm { amount: string; source: string; reference: string; allocateToFees: string }

export function paymentProblem(f: PaymentForm): string | null {
  if (!(Number(f.amount) > 0)) return "Enter the amount received (more than zero)."
  if (!f.source) return "Choose how it was paid."
  if (f.allocateToFees !== "") {
    const a = Number(f.allocateToFees)
    if (!(a >= 0)) return "The amount for fees cannot be negative."
    if (a > Number(f.amount)) return "The amount for fees cannot be more than the payment."
  }
  return null
}

export const feeProblem = (ruleCode: string) => ruleCode ? null : "Choose which approved fee to charge."
export const reasonProblem = (reason: string) => reason.trim() ? null : "Give a reason."

export function waiveProblem(amount: string, reason: string, feesOutstanding: number): string | null {
  if (!(Number(amount) > 0)) return "Enter the amount to waive (more than zero)."
  if (Number(amount) > feesOutstanding) return `Only R ${feesOutstanding.toFixed(2)} of fees is currently owed.`
  return reasonProblem(reason)
}

/** A payment can be reversed once: it must be a PAYMENT with no reversal entry pointing at it. */
export function canReverse(entry: { id: string; entryType: string }, all: { reversalOfId?: string | null }[]): boolean {
  return entry.entryType === "PAYMENT" && !all.some(e => e.reversalOfId === entry.id)
}

/** Sign for display: money coming in is positive, reversals and waivers reduce what was recovered or owed. */
export function signedAmount(entry: { entryType: string; amount: number }): number {
  return entry.entryType === "REVERSAL" || entry.entryType === "FEE_WAIVER" ? -Math.abs(entry.amount) : Math.abs(entry.amount)
}

/** True when the ledger and the invoicing system disagree about what is still owed. */
export const outstandingDiffers = (live: number | null | undefined, snapshot: number | null | undefined) =>
  live != null && snapshot != null && Math.abs(Number(live) - Number(snapshot)) >= 0.005
