// Ledger check (OD-16 step 1): which POS takings reached the ledger. Read-only; nothing here posts anything.

export interface ReconBucket {
  code: string; label: string; explanation: string; notInLedger: boolean; shifts: number
  salesCount: number; salesTotal: number | string; refundsCount: number; refundsTotal: number | string; net: number | string
}
export interface ReconTender { bucket: string; tender: string; salesTotal: number | string; refundsTotal: number | string; net: number | string }
export interface ReconShift {
  id: string; number: string; bucket: string; postingKey: string; journalError: string | null
  salesCount: number; salesTotal: number | string; refundsCount: number; refundsTotal: number | string; net: number | string
}
export interface Recon {
  from: string; to: string; timeZone: string; buckets: ReconBucket[]; tenders: ReconTender[]; shifts: ReconShift[]
  shiftsCapped: boolean; notInLedgerNet: number | string; notes: string[]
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
