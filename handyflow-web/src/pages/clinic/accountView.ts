// Patient account: wording and tones for the claim status of each visit, and small money helpers.
export interface AccountVisit {
  consultationId: string; claimId?: string | null; visitDate?: string | null; chiefComplaint?: string | null
  claimStatus: string; schemeName?: string | null
  charged?: number | null; schemePortion?: number | null; patientPortion?: number | null
  schemeOutstanding?: number | null; paidAgainstVisit?: number | null
}
export interface AccountPayment { id: string; claimId?: string | null; paidAt?: string | null; method: string; amount: number; reference?: string | null }
export interface Account {
  patientId: string; totalCharged: number; schemeShare: number; patientShare: number; paidByPatient: number
  balanceOwing: number; schemeOutstanding: number; visitsNotBilled: number; visits: AccountVisit[]; payments: AccountPayment[]
  /** Money the patient has paid that no visit carries yet (patch 0190). */
  paidOnAccount?: number
}

type Tone = "ok" | "warn" | "info" | "muted" | "bad"
export const CLAIM: Record<string, { label: string; tone: Tone }> = {
  NOT_BILLED: { label: "Not billed yet", tone: "warn" },
  DRAFT: { label: "Claim not sent", tone: "muted" },
  SUBMITTED: { label: "Sent to scheme", tone: "info" },
  ACCEPTED: { label: "Scheme accepted", tone: "info" },
  PARTIAL: { label: "Scheme part-paid", tone: "warn" },
  PAID: { label: "Scheme paid", tone: "ok" },
  CLOSED: { label: "Closed", tone: "ok" },
  REJECTED: { label: "Scheme rejected", tone: "bad" },
  VOIDED: { label: "Voided", tone: "muted" },
}
export const claimStatus = (s: string) => CLAIM[s] ?? { label: s.toLowerCase().replace(/_/g, " "), tone: "muted" as Tone }

/** Rejected and voided claims are not owed, so their amounts are shown struck through rather than added up. */
export const isOwed = (s: string) => s !== "REJECTED" && s !== "VOIDED" && s !== "NOT_BILLED"

export const methodLabel = (m: string) => ({ CASH: "Cash", EFT: "EFT", CARD: "Card" } as Record<string, string>)[m] ?? m

/** What the patient still owes on one visit: their share less what has been linked to it. Nothing for a visit with no claim, or a rejected or voided one. */
export function owedOnVisit(v: AccountVisit): number {
  if (!v.claimId || !isOwed(v.claimStatus)) return 0
  return Math.max(0, Math.round(((v.patientPortion ?? 0) - (v.paidAgainstVisit ?? 0)) * 100) / 100)
}

/** Visits a payment can be put towards, oldest first (the order the server pays them in when none is chosen). */
export function payableVisits(acc: Account): AccountVisit[] {
  return acc.visits.filter(v => owedOnVisit(v) > 0).sort((a, b) => (a.visitDate ?? "").localeCompare(b.visitDate ?? ""))
}

/** The wording of a visit in the "pay towards" list: "12 Sep 2026 · cough · owes R 80.00". */
export function payTowardsLabel(v: AccountVisit, fmtDay: (d: string) => string, fmtR: (n: number) => string): string {
  return [v.visitDate ? fmtDay(v.visitDate) : "Visit", v.chiefComplaint, `owes ${fmtR(owedOnVisit(v))}`].filter(Boolean).join(" · ")
}

/** The note under the figures when payments are not linked to any visit. */
export function onAccountNote(acc: Account): string {
  const n = acc.paidOnAccount ?? 0
  return n > 0 ? `${n.toLocaleString("en-ZA", { minimumFractionDigits: 2 })} of what the patient has paid is not linked to a visit yet.` : ""
}

/** Money handed back to a patient against one of their payments (patch 1000). */
export interface Refund { id: string; paymentId: string; amount: number; reason?: string | null; refundedAt?: string | null; counted?: number | null }

const cents = (n: number) => Math.round(n * 100)

/** What can still be handed back from a payment: what was paid less what has already been handed back. Never below zero. */
export function refundable(p: AccountPayment, refunds: Refund[]): number {
  const back = refunds.filter(r => r.paymentId === p.id).reduce((a, r) => a + cents(r.amount), 0)
  return Math.max(0, cents(p.amount) - back) / 100
}

/** Whether a refund is taken off what the patient paid (patch 1005). Refunds made before that are shown for the record only. */
export const refundCounts = (r: Refund) => cents(r.counted ?? 0) > 0

/** What the refunds taken off what was paid add up to, in rands. */
export function totalCounted(refunds: Refund[]): number {
  return refunds.reduce((a, r) => a + cents(r.counted ?? 0), 0) / 100
}

/** The sentence over the "Handed back" list: how it relates to the figures above. */
export function refundListNote(refunds: Refund[]): string {
  const counted = refunds.filter(refundCounts).length
  if (counted === 0) return "Shown for the record. It does not change the figures above."
  if (counted === refunds.length) return "Money handed back is taken off what the patient paid, so it is already in the figures above."
  return "Money handed back since refunds started counting is taken off what the patient paid. Older refunds are shown for the record only."
}

/** Everything handed back to the patient, in rands. */
export function totalHandedBack(refunds: Refund[]): number {
  return refunds.reduce((a, r) => a + cents(r.amount), 0) / 100
}

export const REFUND_REASON_MIN = 10
export const REFUND_REASON_MAX = 500

/** Why a refund cannot be saved yet, in plain words, or null. */
export function refundProblem(f: { amount: string; bankAccountId: string; reason: string }, max: number): string | null {
  const n = Number(f.amount)
  if (!f.amount.trim() || !(n > 0)) return "Type the amount handed back, more than zero."
  if (Math.abs(n * 100 - Math.round(n * 100)) > 1e-6) return "An amount has at most two decimal places."
  if (cents(n) > cents(max)) return `At most ${max.toLocaleString("en-ZA", { minimumFractionDigits: 2 })} can still be handed back from this payment.`
  if (!f.bankAccountId) return "Choose the bank account the money left."
  const r = f.reason.trim().length
  if (r < REFUND_REASON_MIN) return `Say why, in at least ${REFUND_REASON_MIN} characters.`
  if (r > REFUND_REASON_MAX) return `The reason can be at most ${REFUND_REASON_MAX} characters.`
  return null
}

/** A credit note: it reduces what the patient owes on one visit (patch 1008). The reason is internal and never printed. */
export interface CreditNote { id: string; label: string; claimId: string; amount: number; reason?: string | null; issuedAt?: string | null }

export const CREDIT_REASON_MIN = 10
export const CREDIT_REASON_MAX = 500

/** What can still be credited on a visit. The account already shows the patient's portion after earlier credit notes, so this is that portion. */
export function creditableOnVisit(v: AccountVisit): number {
  if (!v.claimId || !isOwed(v.claimStatus)) return 0
  return Math.max(0, cents(v.patientPortion ?? 0)) / 100
}

/** Why a credit note cannot be issued yet, in plain words, or null. */
export function creditNoteProblem(f: { amount: string; reason: string }, max: number): string | null {
  const n = Number(f.amount)
  if (!f.amount.trim() || !(n > 0)) return "Type the amount to credit, more than zero."
  if (Math.abs(n * 100 - Math.round(n * 100)) > 1e-6) return "An amount has at most two decimal places."
  if (cents(n) > cents(max)) return `At most ${max.toLocaleString("en-ZA", { minimumFractionDigits: 2 })} can still be credited on this visit.`
  const r = f.reason.trim().length
  if (r < CREDIT_REASON_MIN) return `Say why, in at least ${CREDIT_REASON_MIN} characters.`
  if (r > CREDIT_REASON_MAX) return `The reason can be at most ${CREDIT_REASON_MAX} characters.`
  return null
}

/** Everything credited to the patient, in rands. */
export function totalCredited(notes: CreditNote[]): number {
  return notes.reduce((a, c) => a + cents(c.amount), 0) / 100
}

/** The sentence over the credit note list. */
export const CREDIT_NOTE_NOTE = "A credit note lowers what the patient owes on a visit. It is already in the figures above and cannot be changed afterwards. The reason is for the practice and is not printed."

// ── Credit note requests (patch 1022): a second person approves every credit note ───────────────────────────────

export interface CreditNoteRequest {
  id: string; patientId: string; patientName?: string | null; claimId: string; amount: number; reason?: string | null
  requestedBy: string; requestedAt?: string | null; status: "PENDING" | "APPROVED" | "REJECTED" | "WITHDRAWN"
  decidedBy?: string | null; decidedAt?: string | null; decisionNote?: string | null; creditNoteLabel?: string | null
}
export const REQUEST_NOTE_MIN = 10
export const REQUEST_NOTE_MAX = 500
export const REQUEST_NOTE = "A credit note takes effect only when a second person approves it. Until then nothing on the account changes. The reason is for the practice and is not printed."

export function requestStatusLabel(r: CreditNoteRequest): string {
  if (r.status === "PENDING") return "Waiting for a second person"
  if (r.status === "APPROVED") return r.creditNoteLabel ? `Approved · ${r.creditNoteLabel}` : "Approved"
  if (r.status === "REJECTED") return "Turned down"
  return "Taken back"
}
/** Only the person who asked can take a request back; they can never decide it. */
export function canWithdraw(r: CreditNoteRequest, me: string | null | undefined, mayAsk: boolean): boolean { return r.status === "PENDING" && mayAsk && !!me && r.requestedBy === me }
export function canDecide(r: CreditNoteRequest, me: string | null | undefined, mayApprove: boolean): boolean { return r.status === "PENDING" && mayApprove && !!me && r.requestedBy !== me }
/** Why a request cannot be turned down yet, or null. */
export function turnDownProblem(note: string): string | null {
  const n = note.trim().length
  if (n < REQUEST_NOTE_MIN) return `Say why, in at least ${REQUEST_NOTE_MIN} characters.`
  if (n > REQUEST_NOTE_MAX) return `The note can be at most ${REQUEST_NOTE_MAX} characters.`
  return null
}
export const pendingCount = (rs: CreditNoteRequest[]): number => rs.filter(r => r.status === "PENDING").length
