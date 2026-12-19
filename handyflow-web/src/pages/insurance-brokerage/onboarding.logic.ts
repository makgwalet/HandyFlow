// Wording for the client onboarding checklist. The server decides what is allowed; this only saves a round trip and labels things.
// A finished checklist is a record of what staff did, not a statement that any legal requirement is met.

export const ITEM_STATUS = [["REQUESTED", "Requested"], ["RECEIVED", "Received"], ["VERIFIED", "Verified"], ["WAIVED", "Waived"]] as const
export const ONBOARDING_STATUS = [["NOT_STARTED", "Not started"], ["IN_PROGRESS", "In progress"], ["APPROVED", "Approved"], ["REJECTED", "Rejected"], ["ON_HOLD", "On hold"]] as const
export const DECISIONS = [["APPROVED", "Approve"], ["REJECTED", "Reject"], ["ON_HOLD", "Put on hold"], ["REOPENED", "Reopen"]] as const

export type ItemStatus = "REQUESTED" | "RECEIVED" | "VERIFIED" | "WAIVED"

export function labelOf(list: readonly (readonly [string, string])[], code: string): string {
  return list.find(([c]) => c === code)?.[1] ?? code
}

export const ONBOARDING_TONE: Record<string, "neutral" | "info" | "success" | "danger" | "warning"> = {
  NOT_STARTED: "neutral", IN_PROGRESS: "info", APPROVED: "success", REJECTED: "danger", ON_HOLD: "warning",
}

/** What staff can do next with an item. Verifying is for admins; the server enforces that too. */
export function nextSteps(status: string, isAdmin: boolean): { to: ItemStatus; label: string; needs: "evidence" | "reason" | null }[] {
  const out: { to: ItemStatus; label: string; needs: "evidence" | "reason" | null }[] = []
  if (status === "REQUESTED") out.push({ to: "RECEIVED", label: "Mark received", needs: "evidence" })
  if (status === "RECEIVED" && isAdmin) out.push({ to: "VERIFIED", label: "Verify", needs: null })
  if (status === "RECEIVED") out.push({ to: "REQUESTED", label: "Send back", needs: null })
  if (status === "VERIFIED" && isAdmin) out.push({ to: "REQUESTED", label: "Take back", needs: null })
  if (status === "REQUESTED" || status === "RECEIVED") out.push({ to: "WAIVED", label: "Waive", needs: "reason" })
  if (status === "WAIVED") out.push({ to: "REQUESTED", label: "Ask for it again", needs: null })
  return out
}

/** The line shown above the checklist. */
export function readinessNote(status: string, missing: number): string {
  if (status === "NOT_STARTED") return "Onboarding has not been started for this client."
  if (status === "APPROVED") return "Approved. Policies were never held back by this checklist."
  if (missing === 0) return "Every required item is verified or waived. An admin can approve."
  return `${missing} required item${missing === 1 ? " is" : "s are"} not yet verified or waived. This does not stop policies being written.`
}
