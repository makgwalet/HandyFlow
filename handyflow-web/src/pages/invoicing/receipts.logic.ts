// src/pages/invoicing/receipts.logic.ts
//
// The receipts list: the shapes the server sends, the wording of each kind, and the query the filters make.
export interface ReceiptRow {
  id: string; receiptNumber: string; customerId: string | null; kind: string; amount: number; allocated: number; unused: number
  receivedOn: string; method: string | null; reference: string | null
}
export interface ReceiptSummary { count: number; received: number; allocated: number; unused: number }
export interface ReceiptPage { rows: ReceiptRow[]; total: number; summary: ReceiptSummary }

export const RECEIPT_KIND_LABEL: Record<string, string> = { PAYMENT: "Payment", CREDIT_NOTE: "Credit from a credit note", CARRIED_OVERPAYMENT: "Overpayment carried over" }
export const receiptKindLabel = (k: string) => RECEIPT_KIND_LABEL[k] ?? "Receipt"

const METHOD: Record<string, string> = { EFT: "EFT", CASH: "Cash", CARD: "Card", CHEQUE: "Cheque", BANK_TRANSFER: "Bank transfer" }
export const methodLabel = (m: string | null | undefined) => (m ? METHOD[m] ?? m.replace(/_/g, " ").toLowerCase().replace(/^./, c => c.toUpperCase()) : "—")

export interface ReceiptFilters { kind: string; q: string; from: string; to: string; unusedOnly: boolean; page: number; sort: string; asc: boolean; customerId?: string }

/** The query string for the server. Empty filters are left out. */
export function receiptQuery(f: ReceiptFilters, size = 25): string {
  const p = new URLSearchParams()
  if (f.kind && f.kind !== "ALL") p.set("kind", f.kind)
  if (f.q.trim()) p.set("q", f.q.trim())
  if (f.from) p.set("from", f.from)
  if (f.to) p.set("to", f.to)
  if (f.customerId) p.set("customerId", f.customerId)
  if (f.unusedOnly) p.set("unusedOnly", "true")
  p.set("page", String(f.page)); p.set("size", String(size)); p.set("sort", f.sort); p.set("asc", String(f.asc))
  return p.toString()
}

export function isReceiptPage(x: unknown): x is ReceiptPage {
  const p = x as ReceiptPage | null
  return !!p && Array.isArray(p.rows) && typeof p.total === "number" && !!p.summary && typeof p.summary.received === "number"
}
