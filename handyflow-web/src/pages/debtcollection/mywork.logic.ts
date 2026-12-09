// Pure helpers for the My Work screen (Debt Collection work queue).

export const BAND_LABEL: Record<string, string> = { URGENT: "Urgent", HIGH: "High", MEDIUM: "Medium", LOW: "Low" }

export const TYPE_LABEL: Record<string, string> = {
  BROKEN_PTP: "Broken promise to pay",
  PTP_DUE: "Promise to pay due",
  INSTALLMENT_OVERDUE: "Instalment overdue",
  LEGAL_REVIEW: "Legal review",
  DISPUTE_REVIEW: "Dispute review",
  INSTALLMENT_DUE: "Instalment due",
  FOLLOW_UP_DUE: "Follow-up due",
  MANUAL: "Manual task",
}

export const DISPOSITION_LABEL: Record<string, string> = {
  CONTACT_MADE: "Contact made",
  NO_ANSWER_RETRY_SCHEDULED: "No answer, retry scheduled",
  PTP_CAPTURED: "Promise to pay captured",
  PLAN_RECORDED: "Payment plan recorded",
  PAYMENT_CONFIRMED: "Payment confirmed",
  ESCALATED_TO_LEGAL: "Escalated to legal",
  DISPUTE_LOGGED: "Dispute logged",
  WRITE_OFF_RECOMMENDED: "Write-off recommended",
  NO_ACTION_REQUIRED: "No action required",
  OTHER: "Other",
}

/** Outcomes that say nothing happened must be explained in words (same rule as the server). */
export const needsNotes = (disposition: string) => disposition === "NO_ACTION_REQUIRED" || disposition === "OTHER"

export function completeProblem(disposition: string, notes: string): string | null {
  if (!disposition) return "Choose the outcome."
  if (needsNotes(disposition) && notes.trim().length === 0) return "Add a note explaining this outcome."
  return null
}

const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`

export function snoozeProblem(until: string, reason: string, today: Date = new Date()): string | null {
  if (!until) return "Pick the date to come back to this."
  if (until <= iso(today)) return "The date must be in the future."
  if (reason.trim().length === 0) return "Give a reason for snoozing."
  return null
}

/** "3 days overdue", "due today", "due in 2 days", or "" when there is no due date. */
export function dueLabel(dueDate: string | null | undefined, today: Date = new Date()): string {
  if (!dueDate) return ""
  const a = Date.UTC(+dueDate.slice(0, 4), +dueDate.slice(5, 7) - 1, +dueDate.slice(8, 10))
  const b = Date.UTC(today.getFullYear(), today.getMonth(), today.getDate())
  const diff = Math.round((a - b) / 86400000)
  if (diff === 0) return "due today"
  if (diff < 0) return `${-diff} day${diff === -1 ? "" : "s"} overdue`
  return `due in ${diff} day${diff === 1 ? "" : "s"}`
}

export const isOverdue = (dueDate: string | null | undefined, today: Date = new Date()) => dueLabel(dueDate, today).endsWith("overdue")
