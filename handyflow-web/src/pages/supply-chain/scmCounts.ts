// SC5: pure helpers for the stock count screens. No React. The server decides everything again; these only keep obviously wrong input off the wire.

export interface CountLine {
  id: string; countId: string; inventoryId: string; catalogueItemId: string
  expectedQty: number | null; countedQty: number | null; varianceQty: number | null; unitCost: number | null; varianceAmount: number | null
  reasonCode: string | null; status: string | null; reviewReasons: string | null
  reviewedByName: string | null; reviewedAt: string | null; reviewNote: string | null; applied: boolean
}
export interface CountView {
  id: string; countNumber: string; locationId: string; status: string; blind: boolean; notes: string | null; createdByName: string | null
  createdAt: string; submittedAt: string | null; closedAt: string | null; expectedHidden: boolean; lines: CountLine[]
}
export interface CountSummary { id: string; countNumber: string; locationId: string; status: string; blind: boolean; createdAt: string; submittedAt: string | null }

export const REASONS: { code: string; label: string }[] = [
  { code: "MISCOUNT", label: "Miscount" }, { code: "DAMAGED", label: "Damaged" }, { code: "EXPIRED", label: "Expired" },
  { code: "RECEIVING_ERROR", label: "Receiving error" }, { code: "SUSPECTED_THEFT", label: "Suspected theft" },
  { code: "SUSPECTED_FRAUD", label: "Suspected fraud" }, { code: "OTHER", label: "Other" },
]

const COUNT_STATUS: Record<string, string> = { DRAFT: "Counting", SUBMITTED: "Waiting for a manager", CLOSED: "Closed", CANCELLED: "Cancelled" }
export const countStatusText = (s: string) => COUNT_STATUS[s] ?? s

const LINE_STATUS: Record<string, string> = {
  COUNTED: "Counted", NO_VARIANCE: "No difference", AUTO_ACCEPTED: "Adjusted", NEEDS_REVIEW: "Needs a manager",
  APPROVED: "Approved and adjusted", REJECTED_INVESTIGATE: "Rejected: investigate",
}
/** Null status means the server hid it (a blind count that is still being counted). */
export const lineStatusText = (s: string | null) => (s == null ? "" : LINE_STATUS[s] ?? s)

const WHY: Record<string, string> = {
  HIGH_VALUE: "high value", SUSPECTED_THEFT: "suspected theft", SUSPECTED_FRAUD: "suspected fraud", CONTROLLED_ITEM: "controlled item",
  REPEATED_VARIANCE: "repeated difference", VALUE_UNKNOWN: "value unknown (no cost)",
}
/** "HIGH_VALUE,CONTROLLED_ITEM" becomes "high value, controlled item". */
export function whyText(csv: string | null): string {
  if (!csv) return ""
  return csv.split(",").filter(Boolean).map((c) => WHY[c] ?? c).join(", ")
}

export const reasonLabel = (code: string | null) => REASONS.find((r) => r.code === code)?.label ?? code ?? ""

/** A signed quantity: +2, -3, 0. */
export function signed(n: number | null | undefined): string {
  if (n == null) return ""
  const v = Number(n)
  return v > 0 ? `+${v}` : String(v)
}

/** Null when the typed quantity is fine. Empty is fine (not counted yet). */
export function qtyProblem(text: string): string | null {
  const t = text.trim()
  if (t === "") return null
  const n = Number(t)
  if (!Number.isFinite(n)) return "Enter a number"
  if (n < 0) return "A count cannot be negative"
  return null
}

export interface Draft { counted: string; reason: string }

/** The entries to send: only lines where something was typed and every typed quantity is valid. Returns the first problem instead when one is not. */
export function entriesFrom(drafts: Record<string, Draft>): { entries: { lineId: string; countedQty: number; reasonCode: string | null }[]; problem: string | null } {
  const entries: { lineId: string; countedQty: number; reasonCode: string | null }[] = []
  for (const [lineId, d] of Object.entries(drafts)) {
    if (d.counted.trim() === "") continue
    const p = qtyProblem(d.counted)
    if (p) return { entries: [], problem: p }
    entries.push({ lineId, countedQty: Number(d.counted), reasonCode: d.reason ? d.reason : null })
  }
  return { entries, problem: null }
}

/** Starting drafts for a sheet from what the server already holds. */
export function draftsFrom(lines: CountLine[]): Record<string, Draft> {
  const out: Record<string, Draft> = {}
  for (const l of lines) out[l.id] = { counted: l.countedQty == null ? "" : String(l.countedQty), reason: l.reasonCode ?? "" }
  return out
}

/** How many lines still have no counted quantity, counting what is typed on the screen. */
export function uncounted(lines: CountLine[], drafts: Record<string, Draft>): number {
  return lines.filter((l) => (drafts[l.id]?.counted ?? (l.countedQty == null ? "" : String(l.countedQty))).trim() === "").length
}

/** A reason is asked for on screen only when the counter can see the difference. A blind counter is never asked (the server records OTHER). */
export function needsReasonOnScreen(line: CountLine, draftCounted: string, hidden: boolean): boolean {
  if (hidden || line.expectedQty == null || draftCounted.trim() === "") return false
  const n = Number(draftCounted)
  return Number.isFinite(n) && n !== Number(line.expectedQty)
}
