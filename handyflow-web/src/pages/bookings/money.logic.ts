// src/pages/bookings/money.logic.ts
//
// What the booking drawer offers about money, decided in one place so it can be tested.
// An invoice is only ever a draft; a person reviews and issues it in Invoicing.

export type MoneyState = "hidden" | "needsCustomer" | "ready" | "needsFee" | "invoiced" | "noPrice"

/** What to show for a booking. Only finished bookings (completed, or no-show for a fee) can be invoiced. */
export function moneyState(b: { status: string; customerId?: string | null; invoiceId?: string | null; price?: number | null }): MoneyState {
  if (b.invoiceId) return "invoiced"
  if (b.status !== "COMPLETED" && b.status !== "NO_SHOW") return "hidden"
  if (!b.customerId) return "needsCustomer"
  if (b.status === "NO_SHOW") return "needsFee"
  if (!b.price || b.price <= 0) return "noPrice"
  return "ready"
}

/** The no-show fee box: a positive amount up to R1,000,000 with at most two decimals. */
export function feeValue(text: string): { value: number } | { error: string } {
  const t = text.trim().replace(",", ".")
  if (!t) return { error: "Enter the no-show fee." }
  if (!/^\d+(\.\d{1,2})?$/.test(t)) return { error: "Enter an amount like 150 or 150.50." }
  const n = Number(t)
  if (n <= 0) return { error: "The fee must be more than zero." }
  if (n > 1_000_000) return { error: "That fee looks too big." }
  return { value: n }
}

export function invoiceDone(number: string): string {
  return `Draft invoice ${number} created. Open it in Invoicing to check and issue it.`
}

export function failureText(err: unknown, fallback: string): string {
  const e = err as { response?: { data?: { message?: string } } }
  const m = e?.response?.data?.message
  return typeof m === "string" && m.trim() ? m : fallback
}
