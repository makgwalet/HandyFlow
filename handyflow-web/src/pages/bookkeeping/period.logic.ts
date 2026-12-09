// Closing and reopening a client's month: what the screen asks for, mirroring the server's rules.
export const MIN_CLOSE_NOTE = 5
export const MIN_REOPEN_REASON = 10

export type CloseCheck = { unreconciledBankLines: number; draftJournals: number; unsignedBankAccounts?: number; openQueries?: number; message: string }

export const hasBlockers = (c: CloseCheck) => c.unreconciledBankLines > 0 || c.draftJournals > 0 || (c.unsignedBankAccounts ?? 0) > 0 || (c.openQueries ?? 0) > 0

/** Null when the note is good enough to close a month that still has open items. */
export function closeNoteProblem(note: string): string | null {
  return note.trim().length >= MIN_CLOSE_NOTE ? null : `Say why the month is closing (at least ${MIN_CLOSE_NOTE} characters).`
}

export function reopenReasonProblem(reason: string): string | null {
  return reason.trim().length >= MIN_REOPEN_REASON ? null : `Give a reason (at least ${MIN_REOPEN_REASON} characters).`
}

export function closeBody(check: CloseCheck, note: string) {
  return hasBlockers(check) ? { acknowledge: true, note: note.trim() } : { acknowledge: false }
}

export function closeWarning(check: CloseCheck): string {
  const m = check.message.trim()
  return m ? m.charAt(0).toUpperCase() + m.slice(1) + "." : ""
}
