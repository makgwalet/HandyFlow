/** Dates as the user sees them (South Africa), not UTC: `toISOString()` gives yesterday for the first two hours of each day. */
const pad = (n: number) => String(n).padStart(2, "0")

export function isoDate(d: Date): string {
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

export function todayIso(): string {
  return isoDate(new Date())
}

export function plusDaysIso(days: number, from: Date = new Date()): string {
  const d = new Date(from.getFullYear(), from.getMonth(), from.getDate() + days)
  return isoDate(d)
}
