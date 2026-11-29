/**
 * The invoice-ledger repair (INV-01): issued invoices with no issuance journal are posted once, after a person signs off the
 * exact list and a second administrator runs it. Pure helpers for the screen; the server holds the real rules.
 */

export type RepairCategory = "ORIGINAL_DATE" | "PRIOR_PERIOD_CORRECTION" | "UNPOSTABLE"

export interface RepairItem {
  invoiceId: string; invoiceNumber: string; status: string; issuedOn: string | null
  subtotal: number; vatTotal: number; total: number; category: RepairCategory; willBePostedOn: string | null; queuedAsProblem: boolean
}
export interface RepairPreview {
  booksLockedThrough: string | null; count: number; total: number
  counts: { originalDate: number; priorPeriodCorrection: number; unpostable: number }; items: RepairItem[]
}
export interface RepairApproval { id: string; previewHash: string; count: number; expiresAt: string }
export interface RepairResult { posted: number; skipped: number; notes: string[] }

/** The same minimum the server enforces. */
export const MIN_REASON = 10

export function reasonProblem(reason: string): string | null {
  return reason.trim().length < MIN_REASON ? `Give the reason for the repair (at least ${MIN_REASON} characters).` : null
}

export function categoryLabel(c: RepairCategory): string {
  switch (c) {
    case "ORIGINAL_DATE": return "Posted on the invoice date"
    case "PRIOR_PERIOD_CORRECTION": return "Posted today as a prior-period correction"
    default: return "Cannot be posted: books are locked"
  }
}

/** One sentence on what the repair would do, so the person signing off knows the effect. */
export function previewSummary(p: RepairPreview): string {
  if (p.count === 0) return "Every issued invoice has its journal in the ledger."
  const parts: string[] = []
  if (p.counts.originalDate > 0) parts.push(`${p.counts.originalDate} on the original invoice date`)
  if (p.counts.priorPeriodCorrection > 0) parts.push(`${p.counts.priorPeriodCorrection} today as prior-period corrections`)
  if (p.counts.unpostable > 0) parts.push(`${p.counts.unpostable} cannot be posted while the books are locked`)
  return `${p.count} issued invoice${p.count === 1 ? " has" : "s have"} no journal. If approved: ${parts.join(", ")}.`
}

/** Approving needs a reason and something to post. */
export function canApprove(p: RepairPreview | undefined, reason: string): boolean {
  return !!p && p.count - p.counts.unpostable > 0 && reasonProblem(reason) === null
}

export function resultSummary(r: RepairResult): string {
  return `${r.posted} posted${r.skipped > 0 ? `, ${r.skipped} skipped` : ""}.`
}

/** True once the approval's 24 hours are up. */
export function expired(a: RepairApproval, now: Date = new Date()): boolean {
  return new Date(a.expiresAt).getTime() <= now.getTime()
}
