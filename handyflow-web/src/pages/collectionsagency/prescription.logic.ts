// Pure helpers for the prescription watch screen.
export interface PrescriptionSettings { enabled: boolean; years: number; warnDays: number; paymentsInterrupt: boolean; sourceNote: string | null; verifiedByCounsel: boolean }
export const DEFAULT_SETTINGS: PrescriptionSettings = { enabled: false, years: 3, warnDays: 90, paymentsInterrupt: false, sourceNote: null, verifiedByCounsel: false }

export interface WatchRow {
  accountId: string; clientId: string; debtorName: string; accountReference: string | null; currentBalance: number; status: string
  originalDebtDate: string | null; assessment: { countingFrom: string | null; expiryDate: string | null; daysLeft: number | null; band: string }
}
export interface Watch { enabled: boolean; rows: WatchRow[]; unknownCount: number }

export function settingsProblem(s: PrescriptionSettings): string | null {
  if (!Number.isInteger(s.years) || s.years < 1 || s.years > 30) return "The number of years must be a whole number from 1 to 30."
  if (!Number.isInteger(s.warnDays) || s.warnDays < 0 || s.warnDays > 730) return "The warning period must be a whole number of days from 0 to 730."
  if (s.enabled && (s.sourceNote ?? "").trim() === "") return "Say where the period comes from before switching the watch on."
  return null
}

export function eventProblem(date: string, note: string, today: string): string | null {
  if (!date) return "Enter the date."
  if (date > today) return "The date cannot be in the future."
  if (note.trim() === "") return "Write down what happened."
  return null
}

/** Plain words for how long is left. */
export function daysLeftLabel(days: number | null): string {
  if (days === null) return "No date to count from"
  if (days < 0) return `Passed ${-days} day${days === -1 ? "" : "s"} ago`
  if (days === 0) return "Last day"
  return `${days} day${days === 1 ? "" : "s"} left`
}

export const BAND_LABEL: Record<string, string> = { EXPIRED: "May be time-barred", EXPIRING: "Close to the limit" }
