// Aged debtors: what clients owe the practice, by how late it is.
export interface DebtorRow { clientId: string | null; clientName: string; current: number; d1to30: number; d31to60: number; d61to90: number; d90plus: number; total: number; oldestDaysLate: number; invoices: number }
export interface DebtorsReport { asAt: string; rows: DebtorRow[]; totals: DebtorRow }

export const BUCKETS: { key: keyof DebtorRow; label: string }[] = [
  { key: "current", label: "Not yet due" }, { key: "d1to30", label: "1–30 days" }, { key: "d31to60", label: "31–60 days" },
  { key: "d61to90", label: "61–90 days" }, { key: "d90plus", label: "Over 90 days" },
]

/** The share of what is owed that is more than 30 days late, as a whole percent; 0 when nothing is owed. */
export function lateShare(t: DebtorRow): number {
  return t.total > 0 ? Math.round(((t.d31to60 + t.d61to90 + t.d90plus) / t.total) * 100) : 0
}

/** Clients to chase first: anything over 60 days, worst first. */
export const toChase = (rows: DebtorRow[]) => rows.filter(r => r.d61to90 + r.d90plus > 0).sort((a, b) => b.oldestDaysLate - a.oldestDaysLate)
