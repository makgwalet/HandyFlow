// src/pages/invoicing/exports.logic.ts
//
// The CSV of each report: the same figures as on screen, with customer names, one row per line plus a total row.
import { toCsv, type Cell } from "./csv"
import { BUCKETS } from "./customerAccount.logic"
import { debtorName, overdueOf, type DebtorsReport } from "./debtors.logic"
import { methodLabel, receiptKindLabel, type ReceiptRow } from "./receipts.logic"
import { lineLabel, netOf, type SalesReport } from "./sales.logic"

export function debtorsCsv(r: DebtorsReport, names: Record<string, string>): string {
  const t = r.totals
  const rows: Cell[][] = r.rows.map(d => [debtorName(d, names), d.invoices, ...BUCKETS.map(b => d[b.key]), overdueOf(d), d.total])
  rows.push(["All customers", t.invoices, ...BUCKETS.map(b => t[b.key]), t.overdue, t.total])
  return toCsv(["Customer", "Open invoices", ...BUCKETS.map(b => b.label), "Late", "Owed"], rows)
}

export function salesCsv(r: SalesReport, names: Record<string, string>): string {
  const t = r.totals
  const rows: Cell[][] = r.lines.map(l => [lineLabel(l, r.groupBy, names), l.invoices, l.invoiced, l.creditNotes, l.credited, netOf(l), l.invoicedVat - l.creditedVat])
  rows.push(["Total", t.invoices, t.invoiced, t.creditNotes, t.credited, t.net, t.netVat])
  return toCsv([r.groupBy === "MONTH" ? "Month" : "Customer", "Invoices", "Invoiced ex VAT", "Credit notes", "Credited ex VAT", "Sales ex VAT", "VAT"], rows)
}

export function receiptsCsv(rows: ReceiptRow[], names: Record<string, string>): string {
  return toCsv(["Receipt", "Customer", "Kind", "Method", "Reference", "Received", "Amount", "Used", "Credit left"],
    rows.map(r => [r.receiptNumber, r.customerId ? names[r.customerId] ?? "Customer" : "Walk-in client", receiptKindLabel(r.kind), methodLabel(r.method), r.reference, r.receivedOn, r.amount, r.allocated, r.unused]))
}

export const EXPORT_PAGE = 200
export const EXPORT_MAX_PAGES = 50

/** Reads every page of a list through `fetchPage`, up to the cap. `truncated` says there was more than the cap. */
export async function fetchAllPages<T>(fetchPage: (page: number) => Promise<{ rows: T[]; total: number }>): Promise<{ rows: T[]; truncated: boolean }> {
  const rows: T[] = []
  let total = 0
  for (let p = 0; p < EXPORT_MAX_PAGES; p++) {
    const r = await fetchPage(p)
    total = r.total
    rows.push(...r.rows)
    if (r.rows.length === 0 || rows.length >= total) break
  }
  return { rows, truncated: rows.length < total }
}
