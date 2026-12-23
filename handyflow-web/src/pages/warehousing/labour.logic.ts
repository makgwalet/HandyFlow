// Warehouse labour (server patch 0992). Pure helpers; the server checks everything again.

export const LABOUR_TASKS = [["RECEIVE", "Receiving"], ["PUTAWAY", "Putaway"], ["PICK", "Picking"], ["PACK", "Packing"], ["COUNT", "Counting"], ["LOAD", "Loading"], ["OTHER", "Other"]] as const

export const taskLabel = (code: string) => LABOUR_TASKS.find(([c]) => c === code)?.[1] ?? code

export const REASON_MIN = 5
export const REASON_MAX = 500
export const MAX_CORRECTION = 1440
export const MAX_DAYS = 92

/** 0 → "0 min", 45 → "45 min", 125 → "2 h 05 min", -30 → "-30 min". */
export function fmtMinutes(m: number): string {
  const sign = m < 0 ? "-" : ""
  const a = Math.abs(m)
  const h = Math.floor(a / 60), r = a % 60
  if (h === 0) return `${sign}${r} min`
  return `${sign}${h} h ${String(r).padStart(2, "0")} min`
}

/** Whole minutes since a timer started; never negative. */
export function elapsedMinutes(startedAtIso: string, nowMs: number): number {
  const ms = nowMs - new Date(startedAtIso).getTime()
  return ms > 0 ? Math.floor(ms / 60000) : 0
}

const dayMs = 86400000
const parseDay = (iso: string) => Date.parse(`${iso}T00:00:00Z`)
const fmtDay = (ms: number) => new Date(ms).toISOString().slice(0, 10)

/** The last `days` days up to and including today. */
export function defaultRange(todayIso: string, days = 7): { from: string; to: string } {
  return { from: fmtDay(parseDay(todayIso) - (days - 1) * dayMs), to: todayIso }
}

export function rangeProblem(from: string, to: string): string | null {
  if (!from || !to) return "Choose both dates."
  if (to < from) return "The to date is before the from date."
  if ((parseDay(to) - parseDay(from)) / dayMs + 1 > MAX_DAYS) return `Choose at most ${MAX_DAYS} days.`
  return null
}

/** "+30", "-15", "45" → a whole number; anything else → null. */
export function parseMinutes(s: string): number | null {
  const t = s.trim()
  if (!/^[+-]?\d+$/.test(t)) return null
  return Number(t)
}

export interface CorrectionForm { warehouseId: string; userId: string; date: string; taskType: string; minutes: string; reason: string }

export function correctionProblem(f: CorrectionForm, todayIso: string): string | null {
  if (!f.warehouseId) return "Choose a warehouse."
  if (!f.userId) return "Say whose time this is."
  if (!f.date) return "Choose the day."
  if (f.date > todayIso) return "A correction cannot be for a future day."
  if (!LABOUR_TASKS.some(([c]) => c === f.taskType)) return "Choose a task."
  const m = parseMinutes(f.minutes)
  if (m === null || m === 0) return "Type the minutes to add or take off, for example 30 or -15."
  if (Math.abs(m) > MAX_CORRECTION) return `A correction can be at most ${MAX_CORRECTION} minutes either way.`
  const r = f.reason.trim().length
  if (r < REASON_MIN) return `Say why, in at least ${REASON_MIN} characters.`
  if (r > REASON_MAX) return `The reason can be at most ${REASON_MAX} characters.`
  return null
}

export interface HoursRow { date: string; userId: string; userName: string | null; taskType: string; timerMinutes: number; correctionMinutes: number; totalMinutes: number }

/** Total minutes per worker over the rows, by name. */
export function totalsByWorker(rows: HoursRow[]): { userId: string; userName: string; minutes: number }[] {
  const m = new Map<string, { userId: string; userName: string; minutes: number }>()
  for (const r of rows) {
    const cur = m.get(r.userId) ?? { userId: r.userId, userName: r.userName?.trim() || "Unnamed user", minutes: 0 }
    cur.minutes += r.totalMinutes
    m.set(r.userId, cur)
  }
  return [...m.values()].sort((a, b) => a.userName.localeCompare(b.userName) || a.userId.localeCompare(b.userId))
}
