// Phase 2D exchange helpers. The screen only estimates; the server prices both sides and has the last word.

import type { RefundSourceLine } from "./posRefund"
import { refundLinesBody } from "./posRefund"

export interface CartLine { catalogueItemId: string; qty: number; unitPrice: number; discountPct: number }
export interface ReturnedLine extends RefundSourceLine { lineTotal: number }

export type ExchangeKind = "EVEN" | "CUSTOMER_PAYS" | "NEW_IS_LOWER"
export interface ExchangeHint { kind: ExchangeKind; difference: number }

const cents = (n: number) => Math.round(n * 100) / 100

/** What the returned lines come to: the original line total scaled by quantity returned / quantity sold. */
export function estimateReturned(items: ReturnedLine[] | undefined, qtyById: Record<string, string>): number {
  let sum = 0
  for (const li of items ?? []) {
    const sold = Number(li.qty)
    const back = Number(qtyById[li.id] ?? li.qty)
    if (sold > 0 && back > 0) sum += (li.lineTotal * Math.min(back, sold)) / sold
  }
  return cents(sum)
}

export function exchangeHint(returned: number, newTotal: number): ExchangeHint {
  const d = cents(newTotal) - cents(returned)
  if (Math.abs(d) < 0.005) return { kind: "EVEN", difference: 0 }
  return d > 0 ? { kind: "CUSTOMER_PAYS", difference: cents(d) } : { kind: "NEW_IS_LOWER", difference: cents(-d) }
}

export interface ExchangeForm {
  items: ReturnedLine[] | undefined
  qtyById: Record<string, string>
  damagedById: Record<string, boolean>
  reason: string
  reasonCode: string
  cart: CartLine[]
  differenceMethod: "CASH" | "CARD" | "EFT"
  tendered: string
  paymentRef: string
}

/** The request body. Payment fields are sent only when the customer pays a difference. */
export function exchangeBody(f: ExchangeForm, hint: ExchangeHint) {
  const pays = hint.kind === "CUSTOMER_PAYS"
  return {
    returnItems: refundLinesBody(f.items, f.qtyById, f.damagedById),
    reason: f.reason,
    reasonCode: f.reasonCode || undefined,
    newItems: f.cart.map((c) => ({ catalogueItemId: c.catalogueItemId, qty: c.qty, unitPrice: c.unitPrice, discountPct: c.discountPct })),
    differenceMethod: pays ? f.differenceMethod : undefined,
    amountTendered: pays && f.differenceMethod === "CASH" && f.tendered ? Number(f.tendered) : undefined,
    paymentRef: pays && f.differenceMethod !== "CASH" && f.paymentRef ? f.paymentRef : undefined,
  }
}

/** Why the Exchange button should stay greyed out, or null. */
export function exchangeBlock(f: ExchangeForm, hint: ExchangeHint): string | null {
  if (f.cart.length === 0) return "Add the new items to the cart first."
  if (!f.reason.trim()) return "Enter a reason."
  if (hint.kind === "NEW_IS_LOWER") return `The new items cost R${hint.difference.toFixed(2)} less. Refund on its own, then sell the new items.`
  if (hint.kind === "CUSTOMER_PAYS" && f.differenceMethod === "CASH" && Number(f.tendered || 0) < hint.difference) {
    return `Cash handed over must cover R${hint.difference.toFixed(2)}.`
  }
  return null
}
