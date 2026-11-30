// src/pages/invoicing/customerAccount.logic.ts
//
// One customer's account: what they owe, how old it is, and the replies the account page reads.
export interface AccountInvoice { id: string; invoiceNumber: string; dueDate: string | null; total: number; amountPaid: number; creditedAmount: number; balanceDue: number; status: string }
export interface AccountReceipt { id: string; receiptNumber: string; kind: string; amount: number; allocated: number; available: number; receivedOn: string; method: string | null; reference: string | null }
export interface AccountView { customerId: string; owed: number; creditAvailable: number; openInvoices: AccountInvoice[]; creditReceipts: { id: string; receiptNumber: string; available: number }[] }

export const BUCKETS = [
  { key: "current", label: "Not yet due" }, { key: "d30", label: "1 to 30 days" }, { key: "d60", label: "31 to 60 days" },
  { key: "d90", label: "61 to 90 days" }, { key: "d90p", label: "Over 90 days" },
] as const
export type BucketKey = (typeof BUCKETS)[number]["key"]

/** Whole days between the due date and today (negative or zero when not yet due). Dates are the company's day, "2026-11-30". */
export function daysOverdue(dueDate: string | null, today: string): number {
  if (!dueDate) return 0
  const a = Date.parse(dueDate.slice(0, 10) + "T00:00:00Z"), b = Date.parse(today.slice(0, 10) + "T00:00:00Z")
  if (Number.isNaN(a) || Number.isNaN(b)) return 0
  return Math.round((b - a) / 86_400_000)
}

export function bucketOf(days: number): BucketKey {
  if (days <= 0) return "current"
  if (days <= 30) return "d30"
  if (days <= 60) return "d60"
  if (days <= 90) return "d90"
  return "d90p"
}

/** What is owed in each age band; an invoice without a due date counts as not yet due. */
export function ageing(invoices: Pick<AccountInvoice, "dueDate" | "balanceDue">[], today: string): Record<BucketKey, number> {
  const out: Record<BucketKey, number> = { current: 0, d30: 0, d60: 0, d90: 0, d90p: 0 }
  for (const i of invoices) out[bucketOf(daysOverdue(i.dueDate, today))] += Number(i.balanceDue) || 0
  return Object.fromEntries(Object.entries(out).map(([k, v]) => [k, Math.round(v * 100) / 100])) as Record<BucketKey, number>
}

export function isAccount(x: unknown): x is AccountView {
  const a = x as AccountView | null
  return !!a && typeof a.owed === "number" && typeof a.creditAvailable === "number" && Array.isArray(a.openInvoices)
}

export const cleanReceipts = (x: unknown): AccountReceipt[] => (Array.isArray(x) ? (x as AccountReceipt[]).filter(r => !!r && typeof r.id === "string") : [])

/** What the customer really owes after their unused credit: never below zero. */
export const netOwed = (a: Pick<AccountView, "owed" | "creditAvailable">) => Math.max(0, Math.round((a.owed - a.creditAvailable) * 100) / 100)
