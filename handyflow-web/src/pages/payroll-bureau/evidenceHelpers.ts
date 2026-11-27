import type { FilingRow } from "../../types/payFilingEvidence.types"

export type EvidenceFilter = "attention" | "all"

export const KIND_LABEL = { ACKNOWLEDGEMENT: "SARS acknowledgement", PROOF_OF_PAYMENT: "Proof of payment", OTHER: "Other" } as const
export const OUTCOME_LABEL = { NONE: "No outcome yet", ACCEPTED: "Accepted by SARS", QUERIED: "Queried by SARS", PENALTY: "Penalty charged" } as const

/** Overdue, missing its acknowledgement, or queried by SARS. */
export function needsAttention(r: FilingRow): boolean {
  return r.state === "OVERDUE" || r.missingAcknowledgement || r.outcome === "QUERIED" || r.outcome === "PENALTY"
}

export function filterFilings(rows: FilingRow[], filter: EvidenceFilter): FilingRow[] {
  return filter === "all" ? rows : rows.filter(needsAttention)
}

export const MAX_FILE_BYTES = 1_048_576
const TYPES = ["application/pdf", "image/png", "image/jpeg"]

/** Why a file cannot be uploaded, or null. Mirrors the server. */
export function fileProblem(file: { size: number; type: string }): string | null {
  if (file.size <= 0) return "The file is empty."
  if (file.size > MAX_FILE_BYTES) return "The file is larger than 1 MB."
  if (!TYPES.includes(file.type.toLowerCase())) return "Upload a PDF, PNG or JPEG file."
  return null
}

export function referenceProblem(ref: string): string | null {
  const t = ref.trim()
  return t.length < 3 ? "Enter the reference." : t.length > 60 ? "The reference is at most 60 characters." : null
}
