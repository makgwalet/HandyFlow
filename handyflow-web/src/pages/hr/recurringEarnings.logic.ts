// src/pages/hr/recurringEarnings.logic.ts
//
// Recurring taxable earnings (regular allowances): paid with every pay and worked on like salary for PAYE, UIF and SDL.
export const ALLOWANCE_NOTE =
  "An allowance is paid with every pay from its start date until its end date, and is part of that month's pay: PAYE, UIF and SDL are worked on it like salary. It shows on the payslip as other earnings and follows the days paid in a part month. " +
  "Whether a payment is a taxable allowance, and how it is treated, is for your tax adviser."

export interface Allowance {
  id: string; employeeId: string; employeeName: string; description: string; amount: number; startDate: string; endDate: string | null
  basis: string; status: string; createdAt?: string; endedAt?: string | null; endReason?: string | null
}

export const canEnterAllowances = (permissions: string[]) => permissions.includes("PAYROLL_PREPARE")

export interface AllowanceForm { employeeId: string; description: string; amount: string; startDate: string; endDate: string; basis: string }
export const emptyAllowance = (): AllowanceForm => ({ employeeId: "", description: "", amount: "", startDate: "", endDate: "", basis: "" })

export function allowanceProblem(f: AllowanceForm): string | null {
  if (!f.employeeId) return "Choose the employee."
  if (f.description.trim() === "") return "Describe the allowance."
  if (f.description.trim().length > 200) return "The description is too long (200 characters at most)."
  if (!/^\d+(\.\d{1,2})?$/.test(f.amount.trim()) || Number(f.amount) <= 0) return "Enter the amount paid each month, with at most two decimals."
  if (f.startDate === "") return "Say from which pay it starts."
  if (f.endDate !== "" && f.endDate < f.startDate) return "It cannot end before it starts."
  if (f.basis.trim().length < 5) return "Name what the allowance rests on (the contract, letter or policy), so it can be found later."
  return null
}

export const allowanceBody = (f: AllowanceForm) => ({
  description: f.description.trim(), amount: Number(f.amount), startDate: f.startDate, endDate: f.endDate === "" ? null : f.endDate, basis: f.basis.trim(),
})

export const reasonProblem = (reason: string) => (reason.trim().length < 5 ? "Give the reason." : null)
export const allowanceStatus = (a: Allowance) => (a.status === "CANCELLED" ? "Cancelled" : a.status === "PAUSED" ? "Paused" : "Active")
