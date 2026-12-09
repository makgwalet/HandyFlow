// Pure helpers for disputes on agency debtor accounts.
export interface Dispute {
  id: string; debtorAccountId: string; debtorName: string; accountReference: string | null; raisedDate: string
  raisedVia: string; reason: string; status: "OPEN" | "RESOLVED"; outcome: string | null; resolutionNote: string | null; resolvedAt: string | null
}
export const VIA_LABEL: Record<string, string> = { DEBTOR: "The debtor", CLIENT: "The client", OTHER: "Someone else" }
export const OUTCOME_LABEL: Record<string, string> = { DEBT_STANDS: "The debt stands", RETURNED_TO_CLIENT: "Returned to the client" }
export const TERMINAL = ["RECOVERED", "RETURNED_TO_CLIENT", "WRITTEN_OFF", "CLOSED"]

/** Why a dispute cannot be recorded yet, or null. */
export function raiseProblem(via: string, reason: string): string | null {
  if (!via) return "Say who raised the dispute."
  if (reason.trim() === "") return "Write down what is disputed."
  return null
}
/** Why a dispute cannot be resolved yet, or null. */
export function resolveProblem(outcome: string, note: string): string | null {
  if (!outcome) return "Choose how it ended."
  if (note.trim() === "") return "Write down why it ended this way."
  return null
}
export const openOne = (rows: Dispute[]): Dispute | undefined => rows.find(r => r.status === "OPEN")
/** Whole days a dispute has been open, never negative. */
export function daysOpen(raisedDate: string, now: Date = new Date()): number {
  const raised = new Date(raisedDate + "T00:00:00")
  return Math.max(0, Math.floor((now.getTime() - raised.getTime()) / 86400000))
}
