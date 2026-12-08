// What the Billing screen allows on a fee note. Mirrors the server rules (FeeNoteRules).
export const OPEN_STATUSES = ["SENT", "PARTIAL", "OVERDUE"]

export const canPay = (status: string) => OPEN_STATUSES.includes(status)
export const canCancel = (status: string) => status === "DRAFT"
export const canWriteOff = (status: string, balance: number) => OPEN_STATUSES.includes(status) && balance > 0

/** Credit on a fee note: not on a tax invoice (those take a credit note) and only once it has been sent. */
export const canCredit = (status: string, number: string) =>
  (OPEN_STATUSES.includes(status) || status === "PAID") && !number.startsWith("TI-")

export function creditProblem(amount: string, total: number, credited: number, reason: string): string | null {
  const a = parseFloat(amount)
  if (!a || a <= 0) return "Enter an amount above zero."
  if (Math.round(a * 100) / 100 !== a) return "Use at most 2 decimals."
  if (a > total - credited + 0.0001) return `Only R ${(total - credited).toFixed(2)} is left on this fee note to credit.`
  if (reason.trim().length < 5) return "Give a reason (at least 5 characters)."
  return null
}

export function paymentProblem(p: {
  amount: string; balance: number; date: string; invoiceDate: string; today?: string
  bankRequired: boolean; bankAccountId: string
}): string | null {
  const today = p.today ?? new Date().toLocaleDateString("en-CA")
  const amt = parseFloat(p.amount)
  if (!amt || amt <= 0) return "Enter an amount above zero."
  if (amt > p.balance + 0.0001) return `Only R ${p.balance.toFixed(2)} is still owed.`
  if (!p.date) return "Choose the payment date."
  if (p.date > today) return "The payment date cannot be in the future."
  if (p.invoiceDate && p.date < p.invoiceDate.slice(0, 10)) return "The payment date is before the fee note date."
  if (p.bankRequired && !p.bankAccountId) return "Choose the bank account the money went into."
  return null
}

export const LAST_BANK_KEY = "acc-last-bank-account"
export function pickDefaultBank(ids: string[], last: string | null): string {
  if (last && ids.includes(last)) return last
  return ids.length === 1 ? ids[0] : ""
}
