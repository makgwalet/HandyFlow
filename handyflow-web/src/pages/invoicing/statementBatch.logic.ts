// Month-end statements by email.
export interface BatchLine { customerId: string; name: string; email: string | null; balance: number; decision: string }
export interface BatchPreview { periodTo: string; lines: BatchLine[]; counts: Record<string, number>; cut: boolean }
export interface BatchResult { periodTo: string; queued: number; failed: number; counts: Record<string, number>; cut: boolean }

export const DECISION_LABEL: Record<string, string> = {
  SEND: "Will be sent",
  NO_EMAIL: "No usable email address",
  OPTED_OUT: "Asked not to be chased",
  ALREADY_SENT: "Already sent for this date",
  NOT_PICKED: "Not picked",
}

const num = (v: unknown) => (typeof v === "number" && Number.isFinite(v) ? v : 0)
const counts = (v: unknown): Record<string, number> => {
  const out: Record<string, number> = {}
  if (v && typeof v === "object") for (const [k, n] of Object.entries(v as Record<string, unknown>)) out[k] = num(n)
  return out
}

export function readPreview(d: unknown): BatchPreview | null {
  if (!d || typeof d !== "object") return null
  const o = d as Record<string, unknown>
  if (typeof o.periodTo !== "string" || !Array.isArray(o.lines)) return null
  const lines = o.lines.filter((l): l is Record<string, unknown> => !!l && typeof l === "object" && typeof (l as Record<string, unknown>).customerId === "string")
    .map(l => ({ customerId: String(l.customerId), name: String(l.name ?? ""), email: typeof l.email === "string" ? l.email : null, balance: num(l.balance), decision: String(l.decision ?? "") }))
  return { periodTo: o.periodTo, lines, counts: counts(o.counts), cut: o.cut === true }
}

export function readResult(d: unknown): BatchResult | null {
  if (!d || typeof d !== "object") return null
  const o = d as Record<string, unknown>
  if (typeof o.periodTo !== "string") return null
  return { periodTo: o.periodTo, queued: num(o.queued), failed: num(o.failed), counts: counts(o.counts), cut: o.cut === true }
}

/** The last day of the month before today's. */
export function lastMonthEnd(today: Date): string {
  return new Date(Date.UTC(today.getFullYear(), today.getMonth(), 0)).toISOString().slice(0, 10)
}

export const willSend = (p: BatchPreview | null) => p?.counts.SEND ?? 0

export function resultText(r: BatchResult): string {
  const parts = [`${r.queued} statement${r.queued === 1 ? "" : "s"} queued for sending`]
  if (r.failed > 0) parts.push(`${r.failed} could not be queued`)
  if (r.cut) parts.push("there are more customers: run it again for the rest")
  return parts.join("; ") + "."
}
