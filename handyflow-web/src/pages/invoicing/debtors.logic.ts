// src/pages/invoicing/debtors.logic.ts
//
// The debtors report: what each customer owes on open invoices, and how late it is.
import type { BucketKey } from "./customerAccount.logic"

export interface DebtorRow { customerId: string | null; walkinName: string | null; invoices: number; current: number; d30: number; d60: number; d90: number; d90p: number; total: number }
export interface DebtorTotals { customers: number; invoices: number; current: number; d30: number; d60: number; d90: number; d90p: number; total: number; overdue: number }
export interface DebtorsReport { asAt: string; totals: DebtorTotals; rows: DebtorRow[] }

const num = (x: unknown) => (typeof x === "number" && Number.isFinite(x) ? x : 0)

export function isDebtorsReport(x: unknown): x is DebtorsReport {
  const r = x as DebtorsReport | null
  return !!r && typeof r.asAt === "string" && Array.isArray(r.rows) && !!r.totals && typeof r.totals.total === "number"
}

/** What is late on a row: everything past the first band. */
export const overdueOf = (r: Pick<DebtorRow, "d30" | "d60" | "d90" | "d90p">) => Math.round((num(r.d30) + num(r.d60) + num(r.d90) + num(r.d90p)) * 100) / 100

/** The share of what is owed that is late, as a whole percent. */
export function overduePercent(total: number, overdue: number): number {
  if (!(total > 0)) return 0
  return Math.round((overdue * 100) / total)
}

export const LATE_KEYS: BucketKey[] = ["d30", "d60", "d90", "d90p"]

/** Rows matching what the person typed (customer name, or the walk-in name), then ordered. */
export function filterRows(rows: DebtorRow[], names: Record<string, string>, q: string, onlyLate: boolean): DebtorRow[] {
  const needle = q.trim().toLowerCase()
  return rows.filter(r => {
    if (onlyLate && overdueOf(r) <= 0) return false
    if (!needle) return true
    return debtorName(r, names).toLowerCase().includes(needle)
  })
}

export function debtorName(r: Pick<DebtorRow, "customerId" | "walkinName">, names: Record<string, string>): string {
  if (r.customerId) return names[r.customerId] ?? "Customer"
  return r.walkinName?.trim() || "Walk-in client"
}

export type DebtorSort = "name" | "total" | "overdue" | "d90p"
export function sortRows(rows: DebtorRow[], names: Record<string, string>, by: DebtorSort, asc: boolean): DebtorRow[] {
  const key = (r: DebtorRow) => (by === "name" ? debtorName(r, names).toLowerCase() : by === "total" ? num(r.total) : by === "overdue" ? overdueOf(r) : num(r.d90p))
  const sign = asc ? 1 : -1
  return [...rows].sort((a, b) => {
    const x = key(a), y = key(b)
    return x < y ? -sign : x > y ? sign : 0
  })
}
