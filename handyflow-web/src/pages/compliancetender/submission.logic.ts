// src/pages/compliancetender/submission.logic.ts
//
// Pure rules for the submission record card (audit D8): how a tender was handed in and the proof it arrived.
// Mirrors SubmissionRecordRules on the server, which makes the final decision.
export const METHODS: { value: string; label: string }[] = [
  { value: "PORTAL", label: "Online portal" }, { value: "EMAIL", label: "Email" }, { value: "HAND_DELIVERY", label: "Hand delivery" },
  { value: "COURIER", label: "Courier" }, { value: "OTHER", label: "Other" },
]
export const methodLabel = (m: string) => METHODS.find(x => x.value === m)?.label ?? m

export const STATUS_LABELS: Record<string, string> = {
  SUBMITTED: "Waiting for receipt", RECEIPT_CONFIRMED: "Receipt confirmed", FAILED: "Did not go through", SUPERSEDED: "Replaced by a later attempt",
}
export const statusLabel = (s: string) => STATUS_LABELS[s] ?? s

export const MAX_RECEIPT_BYTES = 10 * 1024 * 1024
const RECEIPT_TYPES = ["application/pdf", "image/png", "image/jpeg"]

export interface SubmissionLike { status: string; submittedAt: string }

/** The one that matters: a confirmed receipt if there is one, otherwise the newest still waiting for proof. */
export function currentSubmission<T extends SubmissionLike>(list: T[]): T | null {
  return list.find(s => s.status === "RECEIPT_CONFIRMED") ?? list.find(s => s.status === "SUBMITTED") ?? null
}

/**
 * What the person should know about proof of submission, in words; null when nothing is outstanding.
 * Waiting for a receipt becomes worth saying after two days, so a fresh submission is not nagged about.
 */
export function receiptWarning(list: SubmissionLike[], now: Date): string | null {
  if (list.some(s => s.status === "RECEIPT_CONFIRMED")) return null
  const waiting = list.find(s => s.status === "SUBMITTED")
  if (!waiting) return list.length === 0 ? "Nothing records how this tender was handed in. Record the submission and attach the receipt." : "The last attempt did not go through. Record the new submission."
  const days = (now.getTime() - new Date(waiting.submittedAt).getTime()) / 86_400_000
  return days >= 2 ? "No receipt has been confirmed yet. Attach the issuer's acknowledgement as soon as you have it." : null
}

/** What is wrong with a receipt file before it is sent, in words; null when it is acceptable. */
export function receiptProblem(file: { type: string; size: number } | null): string | null {
  if (!file) return "Choose the receipt file."
  if (file.size <= 0) return "The receipt file is empty."
  if (file.size > MAX_RECEIPT_BYTES) return "The receipt file is larger than 10 MB."
  if (!RECEIPT_TYPES.includes(file.type)) return "The receipt must be a PDF, PNG or JPEG file."
  return null
}

export interface RecordDraft { method: string; destination: string; when: string; confirmationNumber: string }

/** What is missing before the submission can be recorded; null when ready. */
export function recordProblem(d: RecordDraft): string | null {
  if (!d.method) return "Choose how it was submitted."
  if (!d.destination.trim()) return "Say where it was submitted."
  if (d.destination.trim().length > 300) return "The destination is too long."
  return null
}

export function recordBody(d: RecordDraft) {
  return {
    method: d.method, destination: d.destination.trim(),
    submittedAt: d.when ? new Date(d.when).toISOString() : null,
    confirmationNumber: d.confirmationNumber.trim() || null,
  }
}
