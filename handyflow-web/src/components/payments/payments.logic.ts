// What the payment window knows without asking the server. The server checks the same.
export interface InvoicePayment {
  id: string; amount: number; paidOn: string; bankAccountId?: string | null; method?: string | null; reference?: string | null; recordedByName?: string | null
  ledger: "POSTED" | "PROBLEM" | "BY_HAND" | "NOT_POSTED" | "REVERSED"
  reversalReason?: string | null; reversalRequestedBy?: string | null; reversalRequestedByName?: string | null; reversedAt?: string | null; reversedByName?: string | null
}
export interface PaymentsOverview { posts: boolean; secondPersonAbove: number; bankAccounts: { id: string; label: string; linked: boolean }[]; payments: InvoicePayment[] }
export interface PaymentForm { amount: string; paidDate: string; bankAccountId: string; method: string; reference: string }

export const METHODS = [{ value: "EFT", label: "EFT" }, { value: "CARD", label: "Card" }, { value: "CASH", label: "Cash" }, { value: "OTHER", label: "Other" }]
export const LEDGER: Record<InvoicePayment["ledger"], string> = {
  POSTED: "In the ledger", PROBLEM: "Not in the ledger yet", BY_HAND: "Handled by hand in Accounting", NOT_POSTED: "Not posted by HandyFlow", REVERSED: "Reversed",
}
export const rand = (n: number) => new Intl.NumberFormat("en-ZA", { style: "currency", currency: "ZAR" }).format(n)

export function formProblem(f: PaymentForm, balance: number, today: string): string | null {
  const n = Number(f.amount)
  if (f.amount.trim() === "" || !Number.isFinite(n) || n <= 0) return "Enter an amount above 0"
  if (n > balance + 0.005) return `That is more than the ${rand(balance)} still outstanding`
  if (!f.paidDate) return "Enter the day the money was received"
  if (f.paidDate > today) return "The day is in the future"
  return null
}

/** Said before saving, when the payment will not reach the ledger by itself. */
export function bankWarning(o: PaymentsOverview, bankAccountId: string): string | null {
  if (!o.posts) return null
  if (!bankAccountId) return "No bank account chosen. The payment will be saved, but it will not be in the ledger. It will show under Accounting, Posting problems."
  if (!o.bankAccounts.find(b => b.id === bankAccountId)?.linked) return "This bank account is not linked to the ledger. The payment will be saved and will show under Accounting, Posting problems."
  return null
}
export const reasonProblem = (reason: string) => (reason.trim().length < 10 ? "Give the reason, in at least 10 characters" : null)
