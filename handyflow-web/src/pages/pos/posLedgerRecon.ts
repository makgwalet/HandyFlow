// Ledger check (OD-16 step 1): which POS takings reached the ledger. Read-only; nothing here posts anything.

export interface ReconBucket {
  code: string; label: string; explanation: string; notInLedger: boolean; shifts: number
  salesCount: number; salesTotal: number | string; refundsCount: number; refundsTotal: number | string; net: number | string
}
export interface ReconTender { bucket: string; tender: string; salesTotal: number | string; refundsTotal: number | string; net: number | string }
export interface ReconShiftTender { tender: string; salesCount: number; salesTotal: number | string; refundsCount: number; refundsTotal: number | string; net: number | string }
export interface ReconShift {
  tenders?: ReconShiftTender[]
  id: string; number: string; bucket: string; postingKey: string; journalError: string | null
  confirmedEntry?: string | null; postedTotal?: number | string | null; currentTotal?: number | string | null; differs?: boolean | null
  salesCount: number; salesTotal: number | string; refundsCount: number; refundsTotal: number | string; net: number | string
}
export interface Recon {
  from: string; to: string; timeZone: string; buckets: ReconBucket[]; tenders: ReconTender[]; shifts: ReconShift[]
  shiftsCapped: boolean; notInLedgerNet: number | string; shiftsDiffering?: number; driftChecked?: number; notes: string[]
}

/** The line shown above the table. It never says "all good": a clean period says only that POS recorded nothing missing. */
export function headline(r: Pick<Recon, "buckets" | "notInLedgerNet">): string {
  const n = Number(r.notInLedgerNet)
  if (r.buckets.length === 0) return "No sales in this period."
  const missing = r.buckets.filter((b) => b.notInLedger)
  if (missing.length === 0 && n === 0) return "POS has no record of takings missing from the ledger in this period."
  return `${missing.map((b) => b.label.toLowerCase()).join(", ")}: R${n.toFixed(2)} net is not in the ledger.`
}

export function shiftsFor(r: Pick<Recon, "shifts">, code: string): ReconShift[] {
  return r.shifts.filter((s) => s.bucket === code)
}

export function tendersFor(r: Pick<Recon, "tenders">, code: string): ReconTender[] {
  return r.tenders.filter((t) => t.bucket === code)
}

/** Shown when shifts that are in the ledger now total something other than their journal. Never says "fixed". */
export function differenceText(r: Pick<Recon, "shiftsDiffering" | "driftChecked">): string | null {
  const n = r.shiftsDiffering ?? 0
  if (n <= 0) return null
  return `${n} shift${n === 1 ? "" : "s"} in the ledger now ${n === 1 ? "totals" : "total"} something different from the journal. Nothing was changed; ask an accountant to review.`
}

/** The note under a shift: the journal number Accounting reports, and any difference. */
export function shiftNote(s: Pick<ReconShift, "confirmedEntry" | "differs" | "postedTotal" | "currentTotal">): string | null {
  const parts: string[] = []
  if (s.confirmedEntry) parts.push(`Accounting has journal ${s.confirmedEntry}.`)
  if (s.differs) parts.push(`Journal holds R${Number(s.postedTotal).toFixed(2)}; the shift would post R${Number(s.currentTotal).toFixed(2)} now.`)
  return parts.length ? parts.join(" ") : null
}

/** One line per payment method in a shift, for comparing with settlements. Empty when the shift has none. */
export function shiftTenderLines(s: Pick<ReconShift, "tenders">): string[] {
  return (s.tenders ?? []).map((t) => {
    const refunds = Number(t.refundsTotal)
    return `${t.tender}: sales R${Number(t.salesTotal).toFixed(2)}${refunds ? `, refunds R${refunds.toFixed(2)}` : ""}, net R${Number(t.net).toFixed(2)}`
  })
}
