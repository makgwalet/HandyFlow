// src/pages/hr/journalCentres.logic.ts
//
// A cost centre's own expense accounts for the payroll journal. A blank account uses the company's account for that line.
export const CENTRE_NOTE =
  "A cost centre with its own accounts gets its own salaries and employer cost lines in the journal; a blank account uses the company account for that line. " +
  "Cost centres with no accounts here stay in the company lines. A run already posted is never changed. Which accounts are right for your books is a question for your accountant."

export interface CentreAccounts { costCentreId: string; code: string; name: string; salaries: string | null; employerCost: string | null; setAt?: string | null }
export interface CentreView { centres: CentreAccounts[]; note?: string }
export interface CostReportLine { costCentreId: string | null; costCentre: string; employees: number; earnings: number; paye: number; uif: number; sdl: number; netPay: number }
export interface CostReport { payRunId: string; payRunNumber: string; lines: CostReportLine[] }

export const canSetCentreAccounts = (permissions: string[]) => permissions.includes("PAYROLL_CONFIGURATION_ADMIN")

export function centreAccountsProblem(salaries: string, employerCost: string, reason: string): string | null {
  for (const c of [salaries.trim(), employerCost.trim()])
    if (c.length > 20 || c.includes(" ")) return "An account code is at most 20 characters with no spaces."
  return reason.trim().length < 5 ? "Give a reason for the change, so it can be explained later." : null
}

export const centreAccountsBody = (salaries: string, employerCost: string, reason: string) =>
  ({ salaries: salaries.trim() === "" ? null : salaries.trim(), employerCost: employerCost.trim() === "" ? null : employerCost.trim(), reason: reason.trim() })

/** A report is worth showing only when at least one cost centre took part in the run. */
export const hasCentres = (r: CostReport | undefined | null): boolean => !!r && Array.isArray(r.lines) && r.lines.some(l => l.costCentreId != null)
