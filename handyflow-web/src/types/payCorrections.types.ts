export type CorrectionKind = "ARREARS" | "RECOVERY"
export type CorrectionStatus = "RAISED" | "APPROVED" | "COMPLETED" | "REJECTED" | "CANCELLED"

export interface CorrectionInstalment {
  id: string
  sequence: number
  amount: number
  status: "PLANNED" | "APPLIED"
  runId: string | null
  runNumber: string | null
  runStatus: string | null
  appliedAt: string | null
}

export interface Correction {
  id: string
  number: string
  clientId: string
  clientName: string | null
  employeeId: string
  employeeName: string
  kind: CorrectionKind
  totalAmount: number
  instalmentCount: number
  reason: string
  agreementOnFile: boolean
  status: CorrectionStatus
  raisedAt: string
  raisedByName: string | null
  decidedByName: string | null
  decidedAt: string | null
  decisionNote: string | null
  warnings: string[]
  instalments: CorrectionInstalment[]
}

export interface CandidateRun { runId: string; runNumber: string; periodStart: string; periodEnd: string; payDate: string }

export interface RaiseCorrection { employeeId: string; kind: CorrectionKind; amount: number; instalments: number; reason: string; agreementOnFile: boolean }
