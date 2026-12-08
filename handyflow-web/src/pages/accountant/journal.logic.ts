// Journals: when a posted journal can be reversed. The server checks the same rules; this keeps the button honest.
export interface JournalLike { status: string; reversedByJournalId?: string | null; reversesJournalId?: string | null; journalDate?: string }

export function canReverse(j: JournalLike): boolean {
  return j.status === "POSTED" && !j.reversedByJournalId && !j.reversesJournalId
}

/** A message for the user, or null when the reversal can be sent. Dates are YYYY-MM-DD, so they compare as text. */
export function reverseProblem(j: JournalLike, date: string, reason: string): string | null {
  if (!canReverse(j)) return "This journal cannot be reversed"
  if (!date) return "Give the date of the reversal"
  if (j.journalDate && date < j.journalDate) return `The reversal cannot be dated before ${j.journalDate}`
  if (reason.trim().length < 5) return "Say why the journal is being reversed"
  return null
}
