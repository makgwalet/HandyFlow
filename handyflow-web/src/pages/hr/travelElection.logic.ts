// src/pages/hr/travelElection.logic.ts
//
// One person's own taxable share of their travel allowance. Blank means the tax year's share applies. No percentage is suggested here.
export const TRAVEL_NOTE =
  "Blank means the tax year's share applies. A share set here is used for that person in every pay run calculated from now on; runs already calculated keep their figures until recalculated. " +
  "Which share is right depends on how the allowance is paid and used: ask your payroll or tax adviser."

export interface TravelPerson { employeeId: string; employeeName: string; travelAllowance: number | null; taxablePercent: number; setAt?: string | null }
export interface TravelView { people: TravelPerson[]; note?: string }

export const canSetTravelShare = (permissions: string[]) => permissions.includes("PAYROLL_CONFIGURATION_ADMIN")

export function travelShareProblem(percent: string, reason: string): string | null {
  const t = percent.trim()
  if (t !== "") {
    const n = Number(t)
    if (!Number.isFinite(n) || n <= 0 || n > 100) return "The taxable share must be more than 0 and not more than 100 percent."
    if (!/^\d+(\.\d{1,2})?$/.test(t)) return "Use at most two decimal places for the taxable share."
  }
  return reason.trim().length < 5 ? "Give a reason for the change, so it can be explained later." : null
}

export const travelShareBody = (percent: string, reason: string) =>
  ({ taxablePercent: percent.trim() === "" ? null : Number(percent.trim()), reason: reason.trim() })
