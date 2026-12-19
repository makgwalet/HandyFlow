// Small helpers for the sales-by-till/cashier report. Dates are worked out in the browser's own (local) day, not UTC,
// so "today" does not slip a day near midnight in South Africa.

export type GroupBy = "TILL" | "CASHIER"

export interface SalesLine {
  key: string; label: string
  salesCount: number; salesTotal: number
  refundCount: number; refundTotal: number
  netTotal: number; netVat: number
}

export interface SalesByData {
  groupBy: string; from: string; to: string; timeZone: string
  groups: SalesLine[]; totals: SalesLine
}

/** yyyy-mm-dd of a date in the local day. */
export function isoDay(d: Date): string {
  const m = String(d.getMonth() + 1).padStart(2, "0")
  const day = String(d.getDate()).padStart(2, "0")
  return `${d.getFullYear()}-${m}-${day}`
}

/** The last 7 days including today. */
export function defaultRange(today: Date = new Date()): { from: string; to: string } {
  const start = new Date(today.getFullYear(), today.getMonth(), today.getDate() - 6)
  return { from: isoDay(start), to: isoDay(today) }
}

/** Why the range cannot be asked for, or null when it can. Mirrors the server's limit (366 days). */
export function rangeProblem(from: string, to: string): string | null {
  if (!from || !to) return "Choose a from and a to date."
  if (to < from) return "The to date is before the from date."
  const days = Math.round((Date.parse(to) - Date.parse(from)) / 86400000) + 1
  if (days > 366) return "Choose at most 366 days at a time."
  return null
}

export function money(n: number): string {
  return new Intl.NumberFormat("en-ZA", { style: "currency", currency: "ZAR" }).format(n ?? 0)
}
