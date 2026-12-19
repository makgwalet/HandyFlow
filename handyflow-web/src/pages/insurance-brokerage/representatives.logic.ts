// Wording and checks for representatives and training. The server decides; this saves a round trip.
// A record only: nothing is checked against any regulator, no standard is named, there are no targets or pass marks, and no reminders are sent.

export const STATUSES = [["ACTIVE", "Active"], ["SUSPENDED", "Suspended"], ["ENDED", "Ended"]] as const
export const STATUS_TONE: Record<string, "success" | "warning" | "neutral"> = { ACTIVE: "success", SUSPENDED: "warning", ENDED: "neutral" }
export const HOURS_MAX = 1000
export const WINDOW_MIN = 14, WINDOW_MAX = 365

export function statusLabel(code: string): string {
  return STATUSES.find(([c]) => c === code)?.[1] ?? code
}

function looksLikeIdNumber(text: string): boolean {
  let run = 0
  for (const ch of text) {
    if (ch >= "0" && ch <= "9") { run++; if (run >= 13) return true }
    else if (ch !== " " && ch !== "-") run = 0
  }
  return false
}

export interface RepForm { personName: string; userId: string; roleTitle: string; reference: string; startDate: string; endDate: string }

/** The same checks the server makes. Dates are yyyy-mm-dd, so plain string comparison orders them. */
export function repProblem(f: RepForm): string | null {
  const n = f.personName.trim(), r = f.roleTitle.trim()
  if (n.length < 2) return "Enter the person's name"
  if (n.length > 120) return "The name is too long"
  if (r.length < 2) return "Enter the role"
  if (r.length > 80) return "The role is too long"
  if (f.reference.trim().length > 60) return "The reference is too long"
  if (!f.startDate) return "Enter the start date"
  if (f.endDate && f.endDate < f.startDate) return "The end date cannot be before the start date"
  if (looksLikeIdNumber(n) || looksLikeIdNumber(r) || looksLikeIdNumber(f.reference)) return "Do not put identity numbers on a representative"
  return null
}

export function repRequest(f: RepForm) {
  return { personName: f.personName.trim(), userId: f.userId || null, roleTitle: f.roleTitle.trim(), reference: f.reference.trim() || null, startDate: f.startDate, endDate: f.endDate || null }
}

/** What staff can do next with a representative. Nothing once ended. */
export function nextMoves(status: string): { to: string; label: string }[] {
  if (status === "ACTIVE") return [{ to: "SUSPENDED", label: "Suspend" }, { to: "ENDED", label: "End" }]
  if (status === "SUSPENDED") return [{ to: "ACTIVE", label: "Reinstate" }, { to: "ENDED", label: "End" }]
  return []
}

export function endProblem(endDate: string, startDate: string, today: string): string | null {
  if (!endDate) return "Enter the end date"
  if (endDate < startDate) return "The end date cannot be before the start date"
  if (endDate > today) return "The end date cannot be in the future"
  return null
}

export interface TrainingForm { activity: string; provider: string; completedOn: string; hours: string }

export function trainingProblem(f: TrainingForm, today: string): string | null {
  const a = f.activity.trim()
  if (a.length < 3) return "Say what the training was in a few words"
  if (a.length > 200) return "The activity is too long"
  if (f.provider.trim().length > 120) return "The provider is too long"
  if (!f.completedOn) return "Enter the date it was completed"
  if (f.completedOn > today) return "The date completed cannot be in the future"
  const h = Number(f.hours)
  if (f.hours.trim() === "" || !Number.isFinite(h) || h <= 0) return "Enter the hours"
  if (h > HOURS_MAX) return "The hours are too many"
  if (looksLikeIdNumber(a) || looksLikeIdNumber(f.provider)) return "Do not put identity numbers in a training entry"
  return null
}

export function trainingRequest(f: TrainingForm) {
  return { activity: f.activity.trim(), provider: f.provider.trim() || null, completedOn: f.completedOn, hours: Number(f.hours) }
}

export function voidProblem(reason: string): string | null {
  const r = reason.trim()
  if (r.length < 3) return "Say why in a few words"
  if (r.length > 500) return "The reason is too long"
  if (looksLikeIdNumber(r)) return "Do not put identity numbers in a reason"
  return null
}

export function windowProblem(days: string): string | null {
  const n = Number(days)
  if (days.trim() === "" || !Number.isInteger(n) || n < WINDOW_MIN || n > WINDOW_MAX) return `Choose between ${WINDOW_MIN} and ${WINDOW_MAX} days`
  return null
}

export function yearlyHoursProblem(hours: string): string | null {
  if (hours.trim() === "") return null
  const h = Number(hours)
  if (!Number.isFinite(h) || h <= 0 || h > HOURS_MAX) return "Enter hours above zero, or leave it empty"
  return null
}

/** The end-date note on a row: nothing for an ended person or one without an end date. */
export function expiryText(state: string, endDate: string | null): string {
  if (state === "PASSED") return `End date passed (${endDate ?? ""})`
  if (state === "SOON") return `Ends soon (${endDate ?? ""})`
  return ""
}

/** Hours this year, with the company's own yearly figure shown beside it as a note when one is set. */
export function hoursText(hours: number, note: number | null): string {
  const h = `${Number(hours).toFixed(2)} h this year`
  return note == null ? h : `${h} (company note: ${Number(note).toFixed(2)} h a year)`
}
