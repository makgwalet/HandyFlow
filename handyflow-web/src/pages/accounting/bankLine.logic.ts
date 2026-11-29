// What can be done to a bank statement line from the screen. The server decides and explains; this only decides which
// buttons to offer. A line matched to an existing journal line can be un-matched. A line booked by creating a journal
// (NEW_JOURNAL or RULE) is undone in two presses (the reversal is drafted, someone else posts it, then the line is freed).
// Any line that is not matched to an existing journal line can be deleted: the server refuses while it is still booked
// (asks for the journal to be reversed first) or in a signed-off period.

export interface LineState { reconciled: boolean; reconcileKind: string | null }

export const canUnmatch = (t: LineState): boolean => t.reconciled && t.reconcileKind === "MATCHED"

/** Booked by creating a journal (by a person or by a rule): the booking is undone by reversing that journal. */
export const canUndoBooking = (t: LineState): boolean => t.reconciled && (t.reconcileKind === "NEW_JOURNAL" || t.reconcileKind === "RULE")

export const canDelete = (t: LineState): boolean => !canUnmatch(t)

/** The sentence the server sent, else the fallback. Never an object, never "undefined". */
export function apiMessage(e: unknown, fallback: string): string {
  const message = (e as { response?: { data?: { message?: unknown } } } | null)?.response?.data?.message
  return typeof message === "string" && message.trim() ? message : fallback
}
