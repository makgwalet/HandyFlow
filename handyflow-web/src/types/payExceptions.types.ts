export interface ExceptionItem {
  id: string
  runId: string
  runNumber: string | null
  runStatus: string | null
  payDate: string | null
  clientId: string
  clientName: string | null
  consultantUserId: string | null
  consultantName: string | null
  severity: "BLOCK" | "WARN"
  code: string
  employeeId: string | null
  employeeName: string | null
  message: string
  status: "OPEN" | "EXPLAINED" | "CLEARED"
  note: string | null
  explainedByName: string | null
  explainedAt: string | null
  firstSeenAt: string
}

export interface ExceptionWorkspace {
  blocking: number
  open: number
  explained: number
  items: ExceptionItem[]
}
