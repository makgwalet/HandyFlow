// src/pages/hr/coidaEarnings.logic.ts
//
// The Compensation Fund earnings worksheet. The server works it out; the maximum per person is the Fund's figure for the year, typed in by the person.
export const coidaUrl = (year: number, maximum: string) => `/api/v1/hr/coida/earnings?year=${year}&maximum=${encodeURIComponent(maximum.trim())}`
export const coidaCsvUrl = (year: number, maximum: string) => `/api/v1/hr/coida/earnings.csv?year=${year}&maximum=${encodeURIComponent(maximum.trim())}`
export const coidaFile = (year: number) => `COIDA-earnings-${year - 1}-03-to-${year}-02.csv`
export const COIDA_NOTE =
  "A worksheet to complete the Compensation Fund's Return of Earnings from, not the Fund's form. It covers pay paid from 1 March to the last day of February, from finalised pay runs. " +
  "Enter the maximum earnings per person from the Fund's notice for the year: no figure is kept here. Directors and close corporation members are left out of the return and HR does not mark them, so take them out by hand."

export interface CoidaLine { employeeNumber: string; name: string; earnings: number; counted: number; overMaximum: boolean; check: string | null }
export interface CoidaWorksheet { endYear: number; from: string; to: string; maximum: number; people: number; overMaximum: number; totalPaid: number; totalCounted: number; averageEmployees: number; lines: CoidaLine[]; notes: string[] }

export const canSeeCoida = (permissions: string[]) => permissions.includes("PAYROLL_STATUTORY_EXPORT")

export function coidaProblem(year: number, maximum: string): string | null {
  if (!Number.isInteger(year) || year < 2000 || year > 2100) return "Give the year the period ends in (the February), for example 2027."
  const n = Number(maximum.trim())
  if (maximum.trim() === "" || !Number.isFinite(n) || n <= 0) return "Enter the maximum earnings per person for the year, from the Compensation Fund's notice."
  return n > 100000000 ? "That maximum is not credible. Check the Fund's notice." : null
}
export const rand = (n: number) => `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
