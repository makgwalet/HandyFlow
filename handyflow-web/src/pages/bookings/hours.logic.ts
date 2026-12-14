// Pure helpers for the Bookings hours and blocks screens (no React, no network), so they can be tested.

/** Today's date on the user's own calendar as YYYY-MM-DD. (toISOString() gives the UTC date, which is yesterday from 00:00 to 02:00 in South Africa.) */
export function localDate(d: Date = new Date()): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`
}

/** A calendar date moved by some days, as YYYY-MM-DD, without crossing through UTC. */
export function addDaysTo(date: string, days: number): string {
  const [y, m, d] = date.split("-").map(Number)
  return localDate(new Date(y, m - 1, d + days))
}

/** Monday of the week the date falls in. */
export function mondayOf(date: string): string {
  const [y, m, d] = date.split("-").map(Number)
  const dow = new Date(y, m - 1, d).getDay() // 0 = Sunday
  return addDaysTo(date, dow === 0 ? -6 : 1 - dow)
}

/** Days in the order a week reads in South Africa: Monday first. */
export const WEEK = [
  { value: 1, label: "Monday", short: "Mon" }, { value: 2, label: "Tuesday", short: "Tue" }, { value: 3, label: "Wednesday", short: "Wed" },
  { value: 4, label: "Thursday", short: "Thu" }, { value: 5, label: "Friday", short: "Fri" }, { value: 6, label: "Saturday", short: "Sat" },
  { value: 0, label: "Sunday", short: "Sun" },
]
export const WEEKDAYS = [1, 2, 3, 4, 5]

/** Times a shift can start at: 00:00 to 23:30 every 30 minutes. */
export const START_TIMES = Array.from({ length: 48 }, (_, i) => hhmm(i * 30))
/** Times a shift can end at: 00:30 to 23:30, then "24:00" (sent as 00:00, meaning midnight at the end of the day). */
export const END_TIMES = [...Array.from({ length: 47 }, (_, i) => hhmm((i + 1) * 30)), "24:00"]

function hhmm(minutes: number): string {
  return `${String(Math.floor(minutes / 60)).padStart(2, "0")}:${String(minutes % 60).padStart(2, "0")}`
}

/** "08:00:00" or "08:00" -> "08:00". A shift that ends at midnight shows as "24:00". */
export function showTime(t: string | null | undefined, isEnd = false): string {
  if (!t) return ""
  const s = t.slice(0, 5)
  return isEnd && s === "00:00" ? "24:00" : s
}

/** What the server gets for an end time: "24:00" is midnight, sent as "00:00". */
export function sendEnd(t: string): string {
  return t === "24:00" ? "00:00" : t
}

function minutes(t: string): number {
  const [h, m] = t.split(":").map(Number)
  return h * 60 + m
}

/** Why these hours cannot be saved, or null. Times are "HH:MM"; an end of "24:00" means midnight. */
export function hoursError(start: string, end: string): string | null {
  if (!start || !end) return "Choose a start and an end time"
  if (minutes(end) <= minutes(start)) return "The end time must be after the start time"
  return null
}

/** Why this block cannot be saved, or null. Both times blank = the whole day; one without the other is not allowed. */
export function blockError(date: string, start: string, end: string, today: string): string | null {
  if (!date) return "Choose a date"
  if (date < today) return "That date has already passed"
  if (!!start !== !!end) return "Give both a start and an end time, or leave both empty to block the whole day"
  if (start && end && minutes(end) <= minutes(start)) return "The end time must be after the start time"
  return null
}

export interface HoursRow { id: string; staffId: string | null; dayOfWeek: number; startTime: string; endTime: string }

/** One line per weekday: "08:00 – 17:00", or null for a day off. */
export function weekSummary(rows: HoursRow[]): { day: typeof WEEK[number]; row: HoursRow | null }[] {
  return WEEK.map(day => ({ day, row: rows.find(r => r.dayOfWeek === day.value) ?? null }))
}

/** The days a "copy to" action should write to: the chosen days except the one being copied from. */
export function copyTargets(from: number, to: number[]): number[] {
  return to.filter(d => d !== from)
}

/** "Mon 15 Dec" for a YYYY-MM-DD date. */
export function dayLabel(date: string): string {
  const [y, m, d] = date.split("-").map(Number)
  return new Date(y, m - 1, d).toLocaleDateString("en-ZA", { weekday: "short", day: "numeric", month: "short" })
}
