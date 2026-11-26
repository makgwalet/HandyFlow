export type PaymentState = "NO_FILE" | "MADE" | "SENT" | "PAID"

export interface PaymentRow {
  runId: string
  runNumber: string
  clientId: string
  clientName: string | null
  consultantName: string | null
  payDate: string
  totalNet: number | null
  fileId: string | null
  fileNumber: number | null
  paymentCount: number | null
  fileTotal: number | null
  state: PaymentState
  madeByName: string | null
  sentAt: string | null
  paidOn: string | null
  bankReference: string | null
  openReturns: number
  openReturnedAmount: number
  overdue: boolean
}

export interface PaymentOverview {
  today: string
  noFile: number
  made: number
  sent: number
  overdue: number
  openReturns: number
  rows: PaymentRow[]
}

export interface PaymentReturn {
  id: string
  employeeId: string
  employeeName: string
  amount: number
  reason: string
  status: "RETURNED" | "REPAID"
  returnedAt: string
  repaidOn: string | null
  repaidReference: string | null
}

export interface PayableEmployee { employeeId: string; employeeName: string; amount: number }

export interface RunPayments { runId: string; state: PaymentState; returns: PaymentReturn[]; employees: PayableEmployee[] }
