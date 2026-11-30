// src/pages/invoicing/reminders.logic.ts
//
// The overdue reminder settings as the person types them: a list of days, an hour, and a plain-language summary.
export interface ReminderSettings { enabled: boolean; ladder: number[]; sendHour: number; weekdaysOnly: boolean; configured: boolean }

export const MAX_STEPS = 6, MAX_DAYS = 365, MIN_HOUR = 6, MAX_HOUR = 16

/** "1, 3, 7" → [1, 3, 7]; anything that is not a whole number becomes NaN so the check can refuse it. */
export function parseDays(text: string): number[] {
  return text.split(",").map(s => s.trim()).filter(s => s !== "").map(s => (/^\d+$/.test(s) ? Number(s) : NaN))
}

export const formatDays = (days: number[]) => days.join(", ")

/** Null when the list can be saved. Mirrors the server's check so the person is told before pressing Save. */
export function daysError(days: number[]): string | null {
  if (days.length === 0) return "Add at least one reminder day."
  if (days.length > MAX_STEPS) return `Use at most ${MAX_STEPS} reminders.`
  let previous = 0
  for (const d of days) {
    if (!Number.isInteger(d) || d < 1 || d > MAX_DAYS) return `Each reminder must be a whole number of days between 1 and ${MAX_DAYS}.`
    if (d <= previous) return "List the days in increasing order, each one different."
    previous = d
  }
  return null
}

export const hourLabel = (h: number) => `${String(h).padStart(2, "0")}:00`
export const HOURS = Array.from({ length: MAX_HOUR - MIN_HOUR + 1 }, (_, i) => MIN_HOUR + i)

/** One sentence saying what the company's settings do. */
export function summary(s: Pick<ReminderSettings, "enabled" | "ladder" | "sendHour" | "weekdaysOnly">): string {
  if (!s.enabled) return "Overdue reminders are off. Your staff are still alerted when an invoice goes overdue."
  const days = s.ladder.length === 1 ? `${s.ladder[0]} day${s.ladder[0] === 1 ? "" : "s"}` : `${s.ladder.slice(0, -1).join(", ")} and ${s.ladder[s.ladder.length - 1]} days`
  return `Customers are emailed ${days} after an invoice is due, from ${hourLabel(s.sendHour)}${s.weekdaysOnly ? " on weekdays" : ""}.`
}
