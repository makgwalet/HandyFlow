export const STAGE_LABEL: Record<string, string> = { ONBOARDING: "Onboarding", ACTIVE: "Active", PAUSED: "Paused", OFFBOARDING: "Offboarding", CLOSED: "Closed" }

export const MOVE_LABEL: Record<string, string> = {
  ONBOARDING: "Start onboarding", ACTIVE: "Make active", PAUSED: "Pause", OFFBOARDING: "Start offboarding", CLOSED: "Close client",
}

const MIN_REASON = 10

/** The same rule the server applies: routine starts need no reason, everything else needs a real one. */
export function reasonNeeded(from: string, to: string): boolean {
  return !(from === "ACTIVE" && to === "ONBOARDING") && !(from === "ONBOARDING" && to === "ACTIVE")
}

/** Null when the move can be sent. `blockers` are the readiness problems for this move. */
export function moveDraftProblem(from: string, to: string, reason: string, blockers: string[], override: boolean, canOverride: boolean): string | null {
  const reasonOk = reason.trim().length >= MIN_REASON
  if (blockers.length > 0) {
    if (!override) return "Not ready. Fix these first, or move the client anyway if you are a partner."
    if (!canOverride) return "Only a partner can move the client when it is not ready."
    return reasonOk ? null : `Give a reason of at least ${MIN_REASON} characters for moving the client anyway.`
  }
  if (reasonNeeded(from, to) && !reasonOk) return `Give a reason of at least ${MIN_REASON} characters.`
  return null
}
