// Month-end bank reconciliation record (Bookkeeping BK-10, audit B13). Mirrors the server's rule; the server decides.
export const MIN_RECON_NOTE = 10

export interface ReconFigures {
  year: number; month: number; statementOpening: number | null; statementClosing: number | null; linesIn: number; linesOut: number
  statementDifference: number | null; bookBalance: number | null; bookDifference: number | null; unreconciled: number; suggestedOpening: number | null
}
export interface ReconRecord {
  id: string; year: number; month: number; statementOpening: number; statementClosing: number; statementDifference: number
  bookBalance: number | null; bookDifference: number | null; unreconciled: number; note: string | null; signedAt: string; current: boolean
  reviewedBy?: string | null; reviewedAt?: string | null; reviewNote?: string | null
}

/** A typed amount such as "1 650,50" or "R1650.5"; null when it is not a number. */
export function amountOf(text: string): number | null {
  const t = text.replace(/[Rr\s ]/g, "").replace(",", ".")
  if (!/^-?\d+(\.\d{1,2})?$/.test(t)) return null
  return Number(t)
}

export const isClean = (f: ReconFigures) => f.statementDifference === 0 && (f.bookDifference == null || f.bookDifference === 0) && f.unreconciled === 0

/** Why the sign-off button must wait; null when it can go. */
export function signProblem(f: ReconFigures | undefined, note: string): string | null {
  if (!f || f.statementDifference == null) return "Enter the statement's opening and closing balances."
  if (isClean(f)) return null
  return note.trim().length >= MIN_RECON_NOTE ? null : `There are differences or open lines. Say why you are signing off anyway (at least ${MIN_RECON_NOTE} characters).`
}

export const monthName = (y: number, m: number) => new Date(y, m - 1, 1).toLocaleDateString("en-ZA", { month: "long", year: "numeric" })

/** The month before today, as the usual one to reconcile. */
export function lastMonth(today = new Date()): { year: number; month: number } {
  const d = new Date(today.getFullYear(), today.getMonth() - 1, 1)
  return { year: d.getFullYear(), month: d.getMonth() + 1 }
}

/** Where a signed reconciliation stands with a second person. */
export function reviewState(h: Pick<ReconRecord, "current" | "reviewedAt">): "REVIEWED" | "AWAITING" | "REPLACED" {
  if (!h.current) return "REPLACED"
  return h.reviewedAt ? "REVIEWED" : "AWAITING"
}

export const reviewBody = (note: string) => ({ note: note.trim() || null })

export const reviewedMessage = "Reconciliation reviewed."
