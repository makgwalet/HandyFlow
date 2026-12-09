// Corrections: reversing a posted journal, taking a bank line out of its match, and undoing a categorisation.
export const MIN_CORRECTION_REASON = 10

export const correctionReasonProblem = (reason: string): string | null =>
  reason.trim().length >= MIN_CORRECTION_REASON ? null : `Say why in at least ${MIN_CORRECTION_REASON} characters.`

type J = { status: string; reversesEntryId?: string | null; reversedByEntryId?: string | null }

/** Posted, not itself a reversal, not already reversed. The server also checks bank matches, dates and closed months, and says so if it must refuse. */
export const canReverse = (j: J) => j.status === "POSTED" && !j.reversesEntryId && !j.reversedByEntryId

export function reversalNote(j: J, numberOf: (id: string) => string | null): string | null {
  if (j.reversesEntryId) return `Reversal of ${numberOf(j.reversesEntryId) ?? "an earlier journal"}`
  if (j.reversedByEntryId) return `Reversed by ${numberOf(j.reversedByEntryId) ?? "a later journal"}`
  return null
}

/** Only a draft can be deleted; a posted journal is reversed. The server also refuses a draft that a bank line is matched to. */
export const canDiscard = (j: J) => j.status !== "POSTED"
export const discardBody = (reason: string) => ({ reason: reason.trim() || null })
export const discardedMessage = (number: string | null) => `Draft ${number ?? "journal"} deleted. It can be made again.`

export const reverseBody = (date: string, reason: string) => ({ date: date || null, reason: reason.trim() })
export const reasonBody = (reason: string) => ({ reason: reason.trim() })

type T = { reconciled: boolean; bookedJournalId?: string | null }
export const canUnmatch = (t: T) => t.reconciled
/** Undo only where this very line made the journal; otherwise only the match can be removed. */
export const canUndo = (t: T) => t.reconciled && !!t.bookedJournalId

/** Only a line that is matched to nothing; the server also refuses a closed month or an open client query about the line. */
export const canDeleteLine = (t: T) => !t.reconciled
export const lineDeletedMessage = (advice?: string | null) => ["Bank line deleted and the account balance put back. The balance shown after later lines is not recalculated.", advice].filter(Boolean).join(" ")

export const unmatchedMessage = (advice?: string | null) => ["Match removed. The journal was left as it is.", advice].filter(Boolean).join(" ")
export const undoneMessage = (reversal: string | undefined, advice?: string | null) =>
  [`Categorisation undone and reversed${reversal ? ` as ${reversal}` : ""}.`, advice].filter(Boolean).join(" ")
