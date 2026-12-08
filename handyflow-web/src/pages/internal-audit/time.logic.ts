// The audit time log and planned against worked days. The server applies the same checks and decides.

export interface TimeEntry { id: string; userId: string; name: string; workDate: string; hours: number; note: string | null }
export interface Worked { engagementId: string; engagementName: string; hours: number; days: number; entries: TimeEntry[] }
export interface PersonRow { userId: string; name: string; plannedDays: number; workedDays: number; load: string }
export interface EntryRow { entryId: string; area: string; engagementId: string; engagementName: string; plannedDays: number; workedDays: number; load: string; people: PersonRow[] }
export interface YearView { year: number; entries: EntryRow[]; notice: string }

export const EDIT_WINDOW_DAYS = 90

const LOAD: Record<string, string> = { NO_PLAN: "No days planned", NOT_STARTED: "Not started", WITHIN: "Within plan", OVER: "Over plan" }
export const loadLabel = (l: string) => LOAD[l] ?? l

/** Local date as yyyy-mm-dd, for the date field. */
export const isoDate = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`

export const entryProblem = (hours: string, date: string, today: string): string | null => {
  const h = Number(hours)
  if (!hours.trim() || !Number.isFinite(h) || h <= 0) return "Give the hours worked."
  if (h > 24) return "That is more than 24 hours."
  if ((h * 4) % 1 !== 0) return "Hours go in quarter-hour steps."
  if (!date) return "Give the date worked."
  if (date > today) return "Time cannot be logged for a future date."
  const oldest = new Date(today + "T00:00:00"); oldest.setDate(oldest.getDate() - EDIT_WINDOW_DAYS)
  return date < isoDate(oldest) ? `Time older than ${EDIT_WINDOW_DAYS} days cannot be logged.` : null
}

export const workedText = (w: Worked) => w.entries.length === 0 ? "No time logged yet." : `${w.hours} hours logged (${w.days} days at 8 hours to a day).`
export const planText = (r: { plannedDays: number; workedDays: number }) => `${r.workedDays} of ${r.plannedDays} days`
/** Plan entries that need a look first: over plan, then not started, then the rest. */
export const orderYear = (rows: EntryRow[]) => {
  const rank: Record<string, number> = { OVER: 0, NOT_STARTED: 1, WITHIN: 2, NO_PLAN: 3 }
  return [...rows].sort((a, b) => (rank[a.load] ?? 9) - (rank[b.load] ?? 9) || a.engagementName.localeCompare(b.engagementName))
}
