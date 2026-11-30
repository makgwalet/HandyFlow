// src/pages/invoicing/sales.logic.ts
//
// The sales report: what was invoiced in a period, less credit notes, by month or by customer.
export type SalesGroup = "MONTH" | "CUSTOMER"
export interface SalesLine { key: string | null; invoices: number; invoiced: number; invoicedVat: number; creditNotes: number; credited: number; creditedVat: number }
export interface SalesTotals { invoices: number; invoiced: number; invoicedVat: number; creditNotes: number; credited: number; creditedVat: number; net: number; netVat: number; netTotal: number }
export interface SalesReport { from: string; to: string; groupBy: SalesGroup; totals: SalesTotals; lines: SalesLine[] }

const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]

export function isSalesReport(x: unknown): x is SalesReport {
  const r = x as SalesReport | null
  return !!r && typeof r.from === "string" && Array.isArray(r.lines) && !!r.totals && typeof r.totals.net === "number"
}

const r2 = (n: number) => Math.round(n * 100) / 100
export const netOf = (l: Pick<SalesLine, "invoiced" | "credited">) => r2((Number(l.invoiced) || 0) - (Number(l.credited) || 0))

/** "2026-11" as "November 2026"; anything else is shown as it came. */
export function monthLabel(key: string | null): string {
  const m = /^(\d{4})-(0[1-9]|1[0-2])$/.exec(key ?? "")
  return m ? `${MONTHS[Number(m[2]) - 1]} ${m[1]}` : key ?? ""
}

export function lineLabel(l: Pick<SalesLine, "key">, group: SalesGroup, names: Record<string, string>): string {
  if (group === "MONTH") return monthLabel(l.key)
  if (!l.key) return "Walk-in clients"
  return names[l.key] ?? "Customer"
}

/** The bar width of a line against the biggest net line, as a whole percent (negative sales show no bar). */
export function barPercent(net: number, biggest: number): number {
  if (!(net > 0) || !(biggest > 0)) return 0
  return Math.max(1, Math.min(100, Math.round((net * 100) / biggest)))
}

export const salesQuery = (from: string, to: string, group: SalesGroup) => {
  const p = new URLSearchParams({ groupBy: group.toLowerCase() })
  if (from) p.set("from", from)
  if (to) p.set("to", to)
  return p.toString()
}

/** The period's problem as the person should read it, or null. Dates are "2026-11-30". */
export function periodProblem(from: string, to: string): string | null {
  if (!from || !to) return "Choose the first and last day of the period."
  if (to < from) return "The last day is before the first day."
  return null
}
