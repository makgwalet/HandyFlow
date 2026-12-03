export const CHECKLIST_STATUS_LABEL: Record<string, string> = { RECEIVED: "Received", REQUESTED: "Asked for", MISSING: "Missing" }

/** One line summarising how complete the checklist is. */
export function checklistSummary(c: { received: number; requested: number; missing: number; items: unknown[] }): string {
  const total = c.items.length
  if (total === 0) return "No checklist for this client."
  if (c.missing === 0 && c.requested === 0) return `All ${total} usual documents received.`
  return `${c.received} of ${total} received, ${c.requested} asked for, ${c.missing} still missing.`
}

/** A due date for the request must be today or later (the server checks too). */
export function dueDateProblem(due: string, today: string): string | null {
  return due && due < today ? "The due date cannot be in the past." : null
}
