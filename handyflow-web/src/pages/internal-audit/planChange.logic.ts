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

// ── Approved plans change through a request (V1131) ──────────────────────────

/** Once a plan is approved or active, entries are not changed directly: a request goes to a different approver. */
export const changesNeedRequest = (planStatus: string) => planStatus === "APPROVED" || planStatus === "ACTIVE"

export interface PlanChangeRequestRow {
  id: string; planId: string; changeType: string; entryId: string | null; universeEntryId: string | null; areaName: string | null
  plannedQuarter: number | null; rationale: string | null; entryStatus: string | null; summary: string; reason: string
  requestedBy: string | null; requestedAt: string; status: string; decidedBy: string | null; decidedAt: string | null
  decisionNote: string | null; separationWaived: boolean
}
export interface PlanVersionRow {
  id: string; version: number; source: string; reason: string | null; requestId: string | null; createdBy: string | null; createdAt: string
  entries: { entryId: string; area: string; quarter: number | null; status: string; rationale: string | null }[]; changesFromPrevious: string[]
}

export const requestLine = (r: Pick<PlanChangeRequestRow, "areaName" | "summary" | "changeType">) =>
  `${r.areaName ?? "Area"}: ${r.changeType === "ADD_ENTRY" ? r.summary : `change (${r.summary})`}`

export const versionLabel = (v: Pick<PlanVersionRow, "version" | "source">) => `Version ${v.version} · ${v.source === "APPROVAL" ? "as approved" : "after a change"}`

/** Body for POST /plans/{id}/change-requests. A blank quarter or rationale leaves the entry's value alone. */
export function changeRequestBody(kind: "ADD_ENTRY" | "CHANGE_ENTRY", f: { universeEntryId?: string; entryId?: string; plannedQuarter: number | string; rationale: string; status?: string; reason: string }) {
  return {
    changeType: kind, entryId: kind === "CHANGE_ENTRY" ? f.entryId : null, universeEntryId: kind === "ADD_ENTRY" ? f.universeEntryId : null,
    plannedQuarter: f.plannedQuarter === "" ? null : Number(f.plannedQuarter), rationale: f.rationale.trim() || null,
    status: kind === "CHANGE_ENTRY" ? f.status ?? null : null, reason: f.reason.trim(),
  }
}
