// Asking to change an area's risk level after its plan is approved: the checks the server applies, and who may do what.
// The server decides; this avoids failed round trips.

export const MIN_REASON = 10, MAX_REASON = 500
export const SECOND_PERSON_CODE = "SECOND_PERSON_REQUIRED"
export const LEVELS = ["LOW", "MEDIUM", "HIGH", "CRITICAL"] as const

export interface OverrideRequestRow {
  id: string; riskAssessmentId: string; universeEntryId: string; areaName: string; fromRisk: string; requestedRisk: string
  reason: string; requestedBy: string | null; requestedAt: string; status: string
  decidedBy: string | null; decidedAt: string | null; decisionNote: string | null; separationWaived: boolean
}

export function requestProblem(currentFinal: string, requested: string, reason: string): string | null {
  if (!(LEVELS as readonly string[]).includes(requested)) return "Choose Low, Medium, High or Critical."
  if (requested === currentFinal) return `The area is already rated ${currentFinal}.`
  const n = reason.trim().length
  if (n < MIN_REASON || n > MAX_REASON) return `The reason must be ${MIN_REASON} to ${MAX_REASON} characters.`
  return null
}

/** The server says a plan is approved by refusing a direct change with this code. */
export const needsSecondPerson = (code: string | undefined | null) => code === SECOND_PERSON_CODE

/** Approving needs AUDIT_ADMIN or AUDIT_PLAN_APPROVE. The server still refuses the requester unless they give a reason. */
export const canDecide = (isAdmin: boolean, canPlanApprove: boolean) => isAdmin || canPlanApprove

export const isRequester = (r: Pick<OverrideRequestRow, "requestedBy">, myId: string | null) => !!myId && r.requestedBy === myId

export const requestLine = (r: Pick<OverrideRequestRow, "areaName" | "fromRisk" | "requestedRisk">) => `${r.areaName}: ${r.fromRisk} to ${r.requestedRisk}`
