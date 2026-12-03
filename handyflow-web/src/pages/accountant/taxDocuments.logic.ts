export const DOC_LABEL: Record<string, string> = { TAX_INVOICE: "Tax invoice", CREDIT_NOTE: "Credit note" }
export const LEDGER_EFFECT_TEXT: Record<string, string> = { FEE_NOTE: "Posted with the fee note", NOT_POSTED: "Not posted yet" }

/** What is still wrong with a credit note draft, in plain words; null when it can be sent (the server checks the rest). */
export function creditDraftProblem(subtotal: string, vat: string, reason: string): string | null {
  const money = /^\d+(\.\d{1,2})?$/
  if (!money.test(subtotal.trim()) || Number(subtotal) <= 0) return "Enter the amount before VAT, more than zero, with at most two decimals."
  if (!money.test(vat.trim())) return "Enter the VAT amount (0 if none), with at most two decimals."
  if (!reason.trim()) return "Give the reason for the credit note."
  return null
}
