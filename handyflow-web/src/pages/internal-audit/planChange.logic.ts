// What the Plans screen needs to know about changing an annual plan. The server enforces all of this; this only avoids a failed round trip.

export const MIN_REASON = 10, MAX_REASON = 300
export const ENTRY_STATUSES = [
  { value: "PLANNED", label: "Planned" }, { value: "IN_PROGRESS", label: "In progress" },
  { value: "COMPLETED", label: "Completed" }, { value: "DEFERRED", label: "Deferred" },
]

/** A plan that is not a draft needs a reason with every change. */
export const reasonRequired = (planStatus: string) => planStatus !== "DRAFT"
export const isClosed = (planStatus: string) => planStatus === "CLOSED"
/** Entries can only be removed from a draft; later they are marked deferred. */
export const canRemoveEntry = (planStatus: string) => planStatus === "DRAFT"

export function reasonProblem(planStatus: string, reason: string): string | null {
  if (!reasonRequired(planStatus)) return null
  const n = reason.trim().length
  if (n === 0) return "Give a reason for the change."
  if (n < MIN_REASON || n > MAX_REASON) return `The reason must be ${MIN_REASON} to ${MAX_REASON} characters.`
  return null
}

const CHANGE_LABELS: Record<string, string> = {
  ENTRY_ADDED: "Entry added", ENTRY_CHANGED: "Entry changed", ENTRY_REMOVED: "Entry removed", PLAN_APPROVED: "Plan approved",
}
export const changeLabel = (type: string) => CHANGE_LABELS[type] ?? type

export interface PlanChange {
  id: number; revision: number; changeType: string; entryId: string | null; universeEntryName: string | null
  summary: string; reason: string | null; planStatus: string; changedBy: string | null; changedAt: string
}

/** The body for a plan-entry change. Blank reason is left out; a draft plan does not need one. */
export function entryChangeBody(f: { plannedQuarter: number | string; rationale: string; status: string; reason: string }) {
  return {
    plannedQuarter: f.plannedQuarter === "" ? null : Number(f.plannedQuarter),
    rationale: f.rationale.trim() || null, status: f.status, reason: f.reason.trim() || null,
  }
}
