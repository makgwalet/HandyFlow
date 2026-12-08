// Rules the accident case panel shares with the server: claim steps, what each step needs, repair dates and evidence files.
export const CLAIM_STATUSES = ["NOT_CLAIMED", "SUBMITTED", "ASSESSING", "APPROVED", "REJECTED", "SETTLED"] as const

export const CLAIM_LABEL: Record<string, string> = {
  NOT_CLAIMED: "Not claimed", SUBMITTED: "Submitted", ASSESSING: "Being assessed", APPROVED: "Approved", REJECTED: "Rejected", SETTLED: "Settled",
}

/** Where a claim may go next (mirrors ClaimStatus on the server). Staying on the same step is always allowed. */
const NEXT: Record<string, string[]> = {
  NOT_CLAIMED: ["SUBMITTED"],
  SUBMITTED: ["ASSESSING", "APPROVED", "REJECTED", "NOT_CLAIMED"],
  ASSESSING: ["APPROVED", "REJECTED", "NOT_CLAIMED"],
  APPROVED: ["SETTLED", "REJECTED"],
  REJECTED: ["SUBMITTED", "NOT_CLAIMED"],
  SETTLED: [],
}
export const claimChoices = (current: string | null): string[] => { const c = current ?? "NOT_CLAIMED"; return [c, ...(NEXT[c] ?? [])] }

export const EVIDENCE_TYPES: [string, string][] = [
  ["PHOTO", "Photo"], ["POLICE_REPORT", "Police report"], ["THIRD_PARTY_DETAILS", "Other party's details"],
  ["ASSESSOR_REPORT", "Assessor report"], ["QUOTE", "Repair quote"], ["INVOICE", "Repair invoice"], ["OTHER", "Other"],
]
export const MAX_EVIDENCE_BYTES = 15 * 1024 * 1024
export const MAX_EVIDENCE_FILES = 50

export interface ClaimForm {
  status: string; insurer: string; claimNumber: string; excess: string; assessorName: string
  assessmentDate: string; submittedAt: string; settlementAmount: string; settledAt: string
}
export interface RepairForm { repairer: string; repairCost: string; returnedToServiceAt: string }

interface ClaimSource {
  claimStatus: string | null; claimInsurer?: string | null; claimNumber: string | null; claimExcess?: number | null; assessorName?: string | null
  assessmentDate?: string | null; claimSubmittedAt?: string | null; claimSettlementAmount?: number | null; claimSettledAt?: string | null
}
interface RepairSource { repairer?: string | null; repairCost?: number | null; returnedToServiceAt?: string | null }

const text = (v: string | null | undefined) => v ?? ""
const money = (v: number | null | undefined) => (v === null || v === undefined ? "" : String(v))

export const claimFormOf = (a: ClaimSource): ClaimForm => ({
  status: a.claimStatus ?? "NOT_CLAIMED", insurer: text(a.claimInsurer), claimNumber: text(a.claimNumber), excess: money(a.claimExcess),
  assessorName: text(a.assessorName), assessmentDate: text(a.assessmentDate), submittedAt: text(a.claimSubmittedAt),
  settlementAmount: money(a.claimSettlementAmount), settledAt: text(a.claimSettledAt),
})
export const repairFormOf = (a: RepairSource): RepairForm => ({ repairer: text(a.repairer), repairCost: money(a.repairCost), returnedToServiceAt: text(a.returnedToServiceAt) })

const isAmount = (v: string) => v.trim() === "" || (Number.isFinite(Number(v)) && Number(v) >= 0)

/** The first thing wrong with the claim, in plain words, or null when it can be saved. */
export function claimProblem(f: ClaimForm): string | null {
  if (!isAmount(f.excess)) return "The excess must be an amount of zero or more."
  if (!isAmount(f.settlementAmount)) return "The settlement amount must be an amount of zero or more."
  if (f.status === "NOT_CLAIMED") return null
  if (!f.insurer.trim()) return "Enter the insurer once a claim has been lodged."
  if (f.status === "SETTLED") {
    if (f.settlementAmount.trim() === "") return "Enter the settlement amount to mark the claim as settled."
    if (f.submittedAt && f.settledAt && f.settledAt < f.submittedAt) return "The settlement date cannot be before the date the claim was submitted."
  }
  return null
}

const blank = (v: string) => (v.trim() === "" ? null : v.trim())
const amount = (v: string) => (v.trim() === "" ? null : Number(v))

export const claimBody = (f: ClaimForm) => ({
  status: f.status, insurer: blank(f.insurer), claimNumber: blank(f.claimNumber), excess: amount(f.excess), assessorName: blank(f.assessorName),
  assessmentDate: blank(f.assessmentDate), submittedAt: blank(f.submittedAt), settlementAmount: amount(f.settlementAmount), settledAt: blank(f.settledAt),
})

/** `accidentDate` is the yyyy-mm-dd of the accident; a vehicle cannot be back in service before it. */
export function repairProblem(f: RepairForm, accidentDate: string): string | null {
  if (!isAmount(f.repairCost)) return "The repair cost must be an amount of zero or more."
  if (f.returnedToServiceAt && accidentDate && f.returnedToServiceAt < accidentDate) return "The return-to-service date cannot be before the accident date."
  return null
}
export const repairBody = (f: RepairForm) => ({ repairer: blank(f.repairer), repairCost: amount(f.repairCost), returnedToServiceAt: blank(f.returnedToServiceAt) })

/** Why this file cannot be attached, or null. */
export function evidenceProblem(file: File | null, count: number): string | null {
  if (!file) return "Choose a file to attach."
  if (count >= MAX_EVIDENCE_FILES) return `A case can hold at most ${MAX_EVIDENCE_FILES} files.`
  if (file.size > MAX_EVIDENCE_BYTES) return "The file is larger than 15 MB."
  return null
}

export const fileSize = (bytes: number): string => (bytes >= 1048576 ? `${(bytes / 1048576).toFixed(1)} MB` : `${Math.max(1, Math.round(bytes / 1024))} KB`)
