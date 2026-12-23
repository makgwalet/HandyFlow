// Notes from payroll staff to one employee about one payslip. The server checks the same things; nothing is copied from the internal points automatically.
export interface RunNote { id: string; employeeId: string; note: string; createdAt: string; withdrawnAt: string | null }
export interface OwnNote { id: string; note: string; createdAt: string }

export const runNotesUrl = (runId: string) => `/api/v1/hr/pay-runs/${encodeURIComponent(runId)}/employee-notes`
export const withdrawNoteUrl = (noteId: string) => `/api/v1/hr/pay-run-notes/${encodeURIComponent(noteId)}/withdraw`
export const ownNotesUrl = (slipId: string) => `/api/v1/hr/me/payslips/${encodeURIComponent(slipId)}/notes`

export const NOTE_MAX = 300

export function noteProblem(text: string): string | null {
  const t = text.trim()
  if (t.length < 5) return "Write the note for the employee (at least a few words)."
  if (t.length > NOTE_MAX) return `The note is too long (at most ${NOTE_MAX} characters).`
  if (/\d(?:[ -]?\d){12}/.test(t)) return "Do not put an identity number in a note."
  return null
}

/** Notes still showing to the employee first; a list that is not a list of notes shows nothing rather than failing. */
export function cleanNotes<T extends { id: string; note: string }>(rows: unknown): T[] {
  if (!Array.isArray(rows)) return []
  return (rows as T[]).filter(r => r && typeof r.id === "string" && typeof r.note === "string" && r.note.trim() !== "")
}

export const noteHeading = (n: number) => n === 1 ? "1 note from payroll" : `${n} notes from payroll`
