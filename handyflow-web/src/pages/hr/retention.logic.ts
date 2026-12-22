// Words and checks for "Keeping leavers' details". The server holds the rules and refuses a bad request; this only avoids a click that would be refused.

export interface RetentionLeaver { employeeId: string; employeeNumber: string; name: string; endDate: string; eligibleFrom: string; due: boolean; anonymised: boolean }
export interface RetentionView { retention: { years: number | null; setAt: string | null; minimumYears: number }; leavers: RetentionLeaver[] }

export const MIN_YEARS = 5
export const OFF_NOTE = "No period is set, so nobody is anonymised. Details of people who have left are kept."

/** Only payroll configuration access sets the period. */
export const canSetRetention = (permissions: string[]): boolean => permissions.includes("PAYROLL_CONFIGURATION_ADMIN")
/** Anonymising needs HR management and access to sensitive records. */
export const canAnonymise = (permissions: string[]): boolean => permissions.includes("HR_MANAGE") && permissions.includes("HR_SENSITIVE_READ")

export interface RetentionForm { years: string; reason: string }

/** The first problem with what was typed, or null. A blank period is allowed and switches retention off. */
export function retentionProblem(f: RetentionForm): string | null {
  const y = f.years.trim()
  if (y !== "") {
    const n = Number(y)
    if (!Number.isInteger(n)) return "Enter the number of years as a whole number."
    if (n < MIN_YEARS) return `Keep a leaver's details for at least ${MIN_YEARS} years. Tax records are kept for 5 years.`
    if (n > 50) return "The period cannot be more than 50 years."
  }
  if (f.reason.trim().length < 5) return "Give a reason for the change, so it can be explained later."
  return null
}

export const retentionBody = (f: RetentionForm) => ({ years: f.years.trim() === "" ? null : Number(f.years.trim()), reason: f.reason.trim() })

export const summary = (r: RetentionView["retention"]): string =>
  r.years == null ? OFF_NOTE : `Details of people who left are kept for ${r.years} years after their last day. After that an HR manager can anonymise them, one person at a time.`

/** Whether the typed period is what is already saved. */
export const sameAsSaved = (r: RetentionView["retention"], f: RetentionForm): boolean =>
  (f.years.trim() === "" ? null : Number(f.years.trim())) === r.years

export const ANONYMISE_WARNING = "This removes who the person was (ID, tax and bank details, contact details, relatives and name). It cannot be undone. Payslips, pay runs and tax certificates are not changed."
