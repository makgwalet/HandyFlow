import type { LeaveRequest, LeaveStatus } from "../../types/payLeave.types"

export const LEAVE_STATUS_LABEL: Record<LeaveStatus, string> = {
  REQUESTED: "Waiting for a decision", APPROVED: "Approved", REJECTED: "Rejected", CANCELLED: "Cancelled",
}

export type LeaveFilter = "waiting" | "all"

export const filterLeave = (items: LeaveRequest[], filter: LeaveFilter) =>
  filter === "all" ? items : items.filter(r => r.status === "REQUESTED")

export const fmtDays = (n: number) => `${Number.isInteger(n) ? n : n.toFixed(2).replace(/0$/, "")} day${n === 1 ? "" : "s"}`

/** What is wrong with the request form, or null. The server counts the working days. */
export function leaveFormProblem(f: { employeeId: string; leaveTypeId: string; startDate: string; endDate: string }): string | null {
  if (!f.employeeId) return "Choose the employee."
  if (!f.leaveTypeId) return "Choose the kind of leave."
  if (!f.startDate || !f.endDate) return "Say the first and last day of the leave."
  if (f.endDate < f.startDate) return "The last day cannot be before the first day."
  return null
}

export function adjustProblem(f: { employeeId: string; leaveTypeId: string; days: string; reason: string }): string | null {
  if (!f.employeeId) return "Choose the employee."
  if (!f.leaveTypeId) return "Choose the kind of leave."
  const n = Number(f.days)
  if (!f.days.trim() || Number.isNaN(n) || n === 0) return "Enter the days to add, or a minus number to take off."
  if (f.reason.trim().length < 5) return "Say why the balance is being adjusted."
  return null
}
