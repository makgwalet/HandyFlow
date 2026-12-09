// Deadlines on the work queue and the practice setting behind them.
export const MIN_DUE_DAY = 1
export const MAX_DUE_DAY = 28

/** "October 2026" from an ISO date such as 2026-10-01. */
export const monthName = (iso: string) => new Date(iso.slice(0, 7) + "-01T00:00:00").toLocaleDateString("en-ZA", { month: "long", year: "numeric" })

/** A typed due day, or null when it is not a whole number from 1 to 28. */
export function dueDayOf(text: string): number | null {
  const t = text.trim()
  if (!/^\d{1,2}$/.test(t)) return null
  const n = Number(t)
  return n >= MIN_DUE_DAY && n <= MAX_DUE_DAY ? n : null
}
