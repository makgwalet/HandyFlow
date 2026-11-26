export type InputLineType = "VARIABLE_PAY" | "STARTER" | "LEAVER" | "CHANGE"
export interface InputPeriod {
  id: string; clientId: string; clientName: string; periodStart: string; periodEnd: string; payDate: string
  cutoffDate: string | null; status: "OPEN" | "SUBMITTED" | "CLOSED"; notes: string | null; submittedAt: string | null
  lines: number; pending: number; accepted: number; rejected: number; editable: boolean
}
export interface InputLine {
  id: string; type: InputLineType; status: "PENDING" | "ACCEPTED" | "REJECTED"
  employeeId: string | null; employeeName: string | null; componentId: string | null; componentName: string | null
  amount: number | null; firstName: string | null; lastName: string | null; idNumber: string | null; taxNumber: string | null
  startDate: string | null; endDate: string | null; grossSalary: number | null
  bankName: string | null; bankAccountNumber: string | null; bankBranchCode: string | null
  note: string | null; rejectReason: string | null; appliedNote: string | null
}
export interface InputPeriodDetail { period: InputPeriod; lines: InputLine[] }
export interface InputOption { id: string; name: string; code: string | null }
export interface InputOptions { employees: InputOption[]; components: InputOption[] }
export interface AddInputLine {
  type: InputLineType; employeeId?: string | null; componentId?: string | null; amount?: number | null
  firstName?: string | null; lastName?: string | null; idNumber?: string | null; taxNumber?: string | null
  startDate?: string | null; endDate?: string | null; grossSalary?: number | null
  bankName?: string | null; bankAccountNumber?: string | null; bankBranchCode?: string | null; note?: string | null
}
export interface InputQueueRow {
  periodId: string; clientId: string; clientName: string; consultantName: string | null; periodStart: string; periodEnd: string
  payDate: string; cutoffDate: string | null; submittedAt: string | null; pendingLines: number
}

export interface ImportRow {
  rowNumber: number; status: "VALID" | "DUPLICATE" | "ERROR" | "IMPORTED"; problems: string[]; warnings: string[]
  firstName: string | null; lastName: string | null; idNumber: string | null; startDate: string | null; grossSalary: number | null
  payGroup: string | null; employeeNumber: string | null
}
export interface ImportPreview {
  fileName: string; committed: boolean; missingColumns: string[]; ignoredColumns: string[]
  total: number; valid: number; duplicates: number; errors: number; imported: number; rows: ImportRow[]
}
