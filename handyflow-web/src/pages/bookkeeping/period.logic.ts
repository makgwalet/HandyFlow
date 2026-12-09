// Closing and reopening a client's month: what the screen asks for, mirroring the server's rules.
export const MIN_CLOSE_NOTE = 5
export const MIN_REOPEN_REASON = 10

export type CloseCheck = { unreconciledBankLines: number; draftJournals: number; unsignedBankAccounts?: number; openQueries?: number; unreviewedReconciliations?: number; message: string }

export const hasBlockers = (c: CloseCheck) => c.unreconciledBankLines > 0 || c.draftJournals > 0 || (c.unsignedBankAccounts ?? 0) > 0 || (c.openQueries ?? 0) > 0 || (c.unreviewedReconciliations ?? 0) > 0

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

export type PeriodEvent = { id: string; event: string; note: string | null; unreconciled: number; drafts: number; doneBy: string | null; doneByName: string | null; doneAt: string }

/** One line of a month's history, in plain words. */
export function eventText(e: PeriodEvent): string {
  const who = e.doneByName?.trim() || "Someone"
  if (e.event === "REOPENED") return `Reopened by ${who}`
  if (e.event === "CLOSED") {
    const open = [e.unreconciled > 0 ? `${e.unreconciled} bank ${e.unreconciled === 1 ? "line" : "lines"} not categorised` : "", e.drafts > 0 ? `${e.drafts} draft ${e.drafts === 1 ? "journal" : "journals"}` : ""].filter(Boolean)
    return `Closed by ${who}${open.length ? ` with ${open.join(" and ")} still open` : ""}`
  }
  return `${e.event} by ${who}`
}

export const eventWhen = (iso: string) => {
  const d = new Date(iso)
  return Number.isNaN(d.getTime()) ? "" : d.toLocaleString("en-ZA", { dateStyle: "medium", timeStyle: "short" })
}

export type ClientPeriodEvent = PeriodEvent & { periodYear: number; periodMonth: number }

/** A line of the client-wide history: which month it is about, then what happened. */
export function clientEventText(e: ClientPeriodEvent, monthLabel: (y: number, m: number) => string): string {
  return `${monthLabel(e.periodYear, e.periodMonth)}: ${eventText(e)}`
}
