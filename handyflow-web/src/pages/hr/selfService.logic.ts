// Wording and small rules for "My pay" and "My leave". The server finds the person from the login, counts the days and decides;
// this only words things and avoids offering a button the server would refuse.
import { certificateExpected, requestProblem, workingDays, type LeaveForm } from "./leave.logic"

export interface SelfMe { linked: boolean; employeeId: string | null; fullName: string | null; employeeNumber: string | null; jobTitle: string | null; reason: string | null }

export interface MyPayslip {
  id: string; payRunNumber: string; taxYear: number; createdAt: string | null
  grossSalary: number | string | null; totalEarnings: number | string | null; totalDeductions: number | string | null; netPay: number | string | null
  payeAmount: number | string | null; uifEmployee: number | string | null
}

export interface MyBalance {
  id: string; leaveType: string; leaveYear: number
  entitledDays: number | string; takenDays: number | string; pendingDays: number | string; availableDays: number | string
}

export interface MyLeaveRequest {
  id: string; leaveType: string; startDate: string; endDate: string; daysRequested: number | string; reason: string | null
  status: string; rejectionReason: string | null; halfDay: boolean; certificateExpected: boolean; medicalCertificate: boolean
}

const num = (v: number | string | null | undefined): number => (v === null || v === undefined || v === "" ? 0 : Number(v))

/** "R 12 345.60". */
export function rand(v: number | string | null | undefined): string {
  const n = num(v)
  const [whole, cents] = Math.abs(n).toFixed(2).split(".")
  return `${n < 0 ? "-" : ""}R ${whole.replace(/\B(?=(\d{3})+(?!\d))/g, " ")}.${cents}`
}

export const payslipTitle = (p: Pick<MyPayslip, "payRunNumber">): string => `Payslip ${p.payRunNumber}`

export const payslipFileName = (p: Pick<MyPayslip, "payRunNumber">): string =>
  `payslip-${p.payRunNumber}`.replace(/[^A-Za-z0-9._-]+/g, "_") + ".pdf"

/** Newest first, by pay run number when the dates are the same. */
export function newestFirst(rows: MyPayslip[]): MyPayslip[] {
  return [...rows].sort((a, b) => (b.createdAt ?? "").localeCompare(a.createdAt ?? "") || b.payRunNumber.localeCompare(a.payRunNumber))
}

export const LEAVE_LABEL: Record<string, string> = {
  ANNUAL: "Annual", SICK: "Sick", FAMILY_RESPONSIBILITY: "Family responsibility", MATERNITY: "Maternity", PATERNITY: "Paternity", STUDY: "Study", PARENTAL: "Parental", UNPAID: "Unpaid",
}
export const leaveLabel = (t: string): string => LEAVE_LABEL[t] ?? t.charAt(0) + t.slice(1).toLowerCase().replace(/_/g, " ")

export const STATUS_LABEL: Record<string, string> = { PENDING: "Waiting for approval", APPROVED: "Approved", REJECTED: "Not approved", CANCELLED: "Cancelled" }
export const statusLabel = (s: string): string => STATUS_LABEL[s] ?? s

/** "12 days available (8 taken, 2 waiting for approval)". */
export function balanceLine(b: Pick<MyBalance, "availableDays" | "takenDays" | "pendingDays">): string {
  const d = (n: number) => `${n} day${n === 1 ? "" : "s"}`
  const parts: string[] = []
  if (num(b.takenDays) !== 0) parts.push(`${num(b.takenDays)} taken`)
  if (num(b.pendingDays) !== 0) parts.push(`${num(b.pendingDays)} waiting for approval`)
  return `${d(num(b.availableDays))} available` + (parts.length ? ` (${parts.join(", ")})` : "")
}

/** The employee may cancel their own request only while it waits for approval. Anything decided goes to a manager or HR. */
export const canCancelOwn = (r: Pick<MyLeaveRequest, "status">): boolean => r.status === "PENDING"

export const cancelHelp = (r: Pick<MyLeaveRequest, "status">): string | null =>
  r.status === "APPROVED" ? "Approved leave is cancelled by your manager or HR." : null

export interface MyLeaveForm extends LeaveForm { reason: string; medicalCertificate: boolean }
export const EMPTY_MY_LEAVE: MyLeaveForm = { leaveType: "ANNUAL", startDate: "", endDate: "", halfDay: false, reason: "", medicalCertificate: false }

/** First problem with the request, or null. The preview counts weekdays only; the server also takes off public holidays. */
export function myRequestProblem(f: MyLeaveForm): string | null {
  return requestProblem(f, workingDays(f.startDate, f.endDate, f.halfDay))
}

export function myRequestBody(f: MyLeaveForm) {
  return {
    leaveType: f.leaveType, startDate: f.startDate, endDate: f.endDate, halfDay: f.halfDay,
    reason: f.reason.trim() || null, medicalCertificate: f.medicalCertificate,
  }
}

/** A reminder shown while a sick-leave request of more than two working days is being typed. */
export function certificateNote(f: MyLeaveForm): string | null {
  return certificateExpected(f.leaveType, workingDays(f.startDate, f.endDate, f.halfDay))
    ? "Sick leave of more than two working days is expected to come with a medical certificate."
    : null
}

/** What the page says when the login is not linked to an employee record. */
export const notLinkedText = (me: SelfMe | undefined): string =>
  me?.reason ?? "Your login is not linked to an employee record. Ask HR to link it."
