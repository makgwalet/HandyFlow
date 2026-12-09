// Settings for reminding clients about requests they have not answered. The server checks the same limits.
export const MIN_REMINDER_DAYS = 2
export const MAX_REMINDER_DAYS = 60
export const MAX_REMINDERS = 3

/** The number of days typed, or null when it is not a whole number from 2 to 60. */
export function reminderDaysOf(text: string): number | null {
  const t = text.trim()
  if (!/^\d{1,2}$/.test(t)) return null
  const n = Number(t)
  return n >= MIN_REMINDER_DAYS && n <= MAX_REMINDER_DAYS ? n : null
}

export function remindersSummary(on: boolean, days: number): string {
  return on
    ? `On: a client's portal users are emailed when a request has been open ${days} days, then every ${days} days after that, up to ${MAX_REMINDERS} reminders. After that the practice follows up itself.`
    : "Off: clients are not emailed about requests that are still open."
}
