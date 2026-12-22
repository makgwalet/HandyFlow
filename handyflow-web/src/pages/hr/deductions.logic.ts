// src/pages/hr/deductions.logic.ts
//
// Agreed deductions from net pay: loan repayments, union dues, attachment orders and staff purchases. Taken after tax, in priority order.
export const KINDS: { value: string; label: string; needsTotal: boolean }[] = [
  { value: "LOAN", label: "Loan repayment", needsTotal: true },
  { value: "UNION_DUES", label: "Union dues", needsTotal: false },
  { value: "GARNISHEE", label: "Attachment order (garnishee)", needsTotal: true },
  { value: "STAFF_PURCHASE", label: "Staff purchase", needsTotal: true },
  { value: "OTHER", label: "Other deduction", needsTotal: false },
]

export const DEDUCTION_NOTE =
  "Taken from net pay, after tax, so PAYE, UIF and SDL do not change. When net pay is not enough, deductions are taken in priority order (lowest number first) and each takes what fits; the rest stays owing and is not added to the next instalment. " +
  "What may lawfully be deducted, and in what order, is for your labour adviser."

export interface Deduction {
  id: string; employeeId: string; employeeName: string; kind: string; kindLabel: string; description: string; instalment: number
  totalOwed: number | null; taken: number; balance: number | null; startDate: string; priority: number; consentRef: string; status: string
  files: number; createdAt?: string; endedAt?: string | null; endReason?: string | null
}

export const canEnterDeductions = (permissions: string[]) => permissions.includes("PAYROLL_PREPARE")
export const needsTotal = (kind: string) => KINDS.find(k => k.value === kind)?.needsTotal ?? false

export interface DeductionForm { employeeId: string; kind: string; description: string; instalment: string; total: string; startDate: string; priority: string; consentRef: string }
export const emptyForm = (): DeductionForm => ({ employeeId: "", kind: "LOAN", description: "", instalment: "", total: "", startDate: "", priority: "", consentRef: "" })

const money = (t: string) => /^\d+(\.\d{1,2})?$/.test(t.trim())

export function deductionProblem(f: DeductionForm): string | null {
  if (!f.employeeId) return "Choose the employee."
  if (f.description.trim() === "") return "Describe the deduction."
  if (f.description.trim().length > 200) return "The description is too long (200 characters at most)."
  if (!money(f.instalment) || Number(f.instalment) <= 0) return "Enter the amount taken each pay, with at most two decimals."
  if (needsTotal(f.kind) && f.total.trim() === "") return "Enter the total owed, so the deduction stops when it is paid."
  if (f.total.trim() !== "") {
    if (!money(f.total) || Number(f.total) <= 0) return "The total owed must be more than zero, with at most two decimals."
    if (Number(f.instalment) > Number(f.total)) return "The amount taken each pay cannot be more than the total owed."
  }
  if (f.startDate === "") return "Say from which pay it starts."
  if (f.priority.trim() !== "" && !(/^\d+$/.test(f.priority.trim()) && Number(f.priority) >= 1 && Number(f.priority) <= 1000)) return "Priority is a number from 1 to 1000; the lowest is taken first."
  if (f.consentRef.trim().length < 5) return "Name the signed consent, court order or agreement this rests on, so it can be found later."
  return null
}

export const deductionBody = (f: DeductionForm) => ({
  kind: f.kind, description: f.description.trim(), instalment: Number(f.instalment), totalOwed: f.total.trim() === "" ? null : Number(f.total),
  startDate: f.startDate, priority: f.priority.trim() === "" ? null : Number(f.priority), consentRef: f.consentRef.trim(),
})

export const reasonProblem = (reason: string) => (reason.trim().length < 5 ? "Give the reason." : null)

export const statusText = (d: Deduction): string =>
  d.status === "CANCELLED" ? "Cancelled" : d.status === "PAUSED" ? "Paused" : d.balance != null && d.balance <= 0 ? "Paid off" : "Active"
