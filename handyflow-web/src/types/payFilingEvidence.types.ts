export type EvidenceKind = "ACKNOWLEDGEMENT" | "PROOF_OF_PAYMENT" | "OTHER"
export type EvidenceOutcome = "NONE" | "ACCEPTED" | "QUERIED" | "PENALTY"

export interface EvidenceFile { id: string; kind: EvidenceKind; fileName: string; sizeBytes: number; uploadedAt: string }

export interface FilingRow {
  deadlineId: string
  clientId: string
  clientName: string | null
  consultantName: string | null
  type: string
  label: string
  dueDate: string
  state: "PENDING" | "OVERDUE" | "FILED"
  filedOn: string | null
  filingReference: string | null
  late: boolean
  dueAmount: number | null
  paymentAmount: number | null
  paidOn: string | null
  paymentReference: string | null
  outcome: EvidenceOutcome
  outcomeNote: string | null
  missingAcknowledgement: boolean
  files: EvidenceFile[]
}

export interface FilingOverview { today: string; overdue: number; missingAcknowledgement: number; queried: number; rows: FilingRow[] }
