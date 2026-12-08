// What the engagement Lifecycle tab needs to know. The server enforces all of this; this only avoids a failed round trip.

export const MIN_TEXT = 10, MAX_TEXT = 500

export interface DeclarationRow { userId: string; name: string; role: string; hasConflict: boolean | null; description: string | null; declaredAt: string | null }
export interface StartRequestRow {
  id: string; note: string | null; requestedBy: string | null; requestedAt: string; status: string; decidedBy: string | null; decidedAt: string | null
  decisionNote: string | null; separationWaived: boolean; conflictsAccepted: boolean
}
export interface LifecycleView {
  engagementId: string; name: string; status: string; notReady: string[]; team: DeclarationRow[]; conflicts: number
  startRequest: StartRequestRow | null; issuedReport: boolean
}

const STATUS_LABELS: Record<string, string> = { PLANNING: "Planning", FIELDWORK: "Fieldwork", REPORTING: "Reporting", CLOSED: "Closed" }
export const statusLabel = (s: string) => STATUS_LABELS[s] ?? s
export const STEPS = ["PLANNING", "FIELDWORK", "REPORTING", "CLOSED"] as const

export function declarationText(d: DeclarationRow): string {
  if (d.hasConflict === null || d.hasConflict === undefined) return "Has not declared"
  return d.hasConflict ? `Conflict: ${d.description ?? ""}` : "No conflict"
}

export function declarationProblem(hasConflict: boolean, description: string): string | null {
  if (!hasConflict) return null
  const n = description.trim().length
  return n < MIN_TEXT || n > MAX_TEXT ? `Describe the conflict in ${MIN_TEXT} to ${MAX_TEXT} characters.` : null
}

export const waiting = (v: LifecycleView) => v.startRequest?.status === "PENDING" ? v.startRequest : null
/** The button to ask for a start shows only in planning, with nothing waiting. The server also refuses it until the checklist is clear. */
export const canAskToStart = (v: LifecycleView) => v.status === "PLANNING" && !waiting(v)

export interface Move { to: "REPORTING" | "FIELDWORK" | "CLOSED"; label: string; needsReason: boolean }
/** Moves from the current status. Going back needs a reason; closing needs one only when no report has been issued. */
export function movesFrom(v: LifecycleView): Move[] {
  if (v.status === "FIELDWORK") return [{ to: "REPORTING", label: "Move to reporting", needsReason: false }]
  if (v.status === "REPORTING") return [
    { to: "CLOSED", label: "Close engagement", needsReason: !v.issuedReport },
    { to: "FIELDWORK", label: "Back to fieldwork", needsReason: true },
  ]
  return []
}

export const reasonProblem = (reason: string): string | null => {
  const n = reason.trim().length
  return n < MIN_TEXT || n > MAX_TEXT ? `Give a reason of ${MIN_TEXT} to ${MAX_TEXT} characters.` : null
}

export const CONFLICT_CODE = "CONFLICT_ACCEPTANCE_REQUIRED", SEPARATION_CODE = "SEGREGATION_OF_DUTIES"
