// Insurance front end (both the internal Insurance module and Insurance Brokerage): what the forms offer, what a policy may
// do in each status, and how soon it runs out. The checks mirror the server's own so people see the reason before pressing a
// button; the server still decides.

export const LINES = [["MOTOR", "Motor"], ["PROPERTY", "Property"], ["EQUIPMENT", "Equipment"], ["LIABILITY", "Liability"], ["OTHER", "Other"]] as const
export const ASSET_TYPES = [["VEHICLE", "Vehicle"], ["PROPERTY", "Property"], ["EQUIPMENT", "Equipment"], ["OTHER", "Other"]] as const
export const FREQUENCIES = [["MONTHLY", "Monthly"], ["QUARTERLY", "Quarterly"], ["ANNUAL", "Annual"]] as const
export const STATUS_LABEL: Record<string, string> = {
  QUOTE: "Quote", BOUND: "Bound", SCHEDULED: "Starts later", ACTIVE: "Active", LAPSED: "Lapsed", CANCELLED: "Cancelled", EXPIRED: "Expired", RENEWED: "Renewed",
}
export type Tone = "neutral" | "info" | "success" | "warning" | "danger"
export const statusTone = (s: string): Tone =>
  ({ QUOTE: "info", BOUND: "info", SCHEDULED: "info", ACTIVE: "success", LAPSED: "warning", CANCELLED: "danger", EXPIRED: "neutral", RENEWED: "neutral" } as Record<string, Tone>)[s] ?? "neutral"
export const labelOf = (pairs: readonly (readonly [string, string])[], v: string | null | undefined) => pairs.find(p => p[0] === v)?.[1] ?? v ?? "—"

export type Action = "edit" | "bind" | "activate" | "lapse" | "reinstate" | "cancel" | "renew"
/** What can be done to a policy in this status. `brokerage` adds the quote -> bound -> active steps. */
export function actionsFor(status: string, brokerage: boolean): Action[] {
  switch (status) {
    case "QUOTE": return brokerage ? ["edit", "bind", "cancel"] : []
    case "BOUND": return ["edit", "activate", "cancel"]
    case "SCHEDULED": return ["edit", "cancel"]
    case "ACTIVE": return ["edit", "lapse", "renew", "cancel"]
    case "LAPSED": return ["edit", "reinstate", "renew", "cancel"]
    default: return [] // CANCELLED, EXPIRED, RENEWED are finished
  }
}

const DAY = 86_400_000
const asDate = (d: string) => new Date(d.length === 10 ? d + "T00:00:00" : d)
/** Whole days from `today` to expiry (negative once past); null when there is no date. */
export function daysToExpiry(expiry: string | null | undefined, today = new Date()): number | null {
  if (!expiry) return null
  const t = new Date(today.getFullYear(), today.getMonth(), today.getDate()).getTime()
  return Math.round((asDate(expiry).getTime() - t) / DAY)
}
export const EXPIRY_WINDOW = 60
/** Only cover that is in force can be "running out"; everything else just shows its date. */
export function expiryNote(status: string, expiry: string | null | undefined, today = new Date()): { text: string; tone: Tone } | null {
  if (status !== "ACTIVE" && status !== "LAPSED") return null
  const d = daysToExpiry(expiry, today)
  if (d == null) return null
  if (d < 0) return { text: `Ran out ${-d} day${-d === 1 ? "" : "s"} ago`, tone: "danger" }
  if (d === 0) return { text: "Runs out today", tone: "danger" }
  if (d <= EXPIRY_WINDOW) return { text: `Runs out in ${d} day${d === 1 ? "" : "s"}`, tone: d <= 14 ? "danger" : "warning" }
  return null
}

export interface TermForm { policyNumber: string; premiumAmount: string; sumInsured: string; startDate: string; expiryDate: string }
/** A renewal starts the day after the old term ends and runs a year, which the person can change. */
export function renewalDefaults(expiry: string | null | undefined, sumInsured: number | null | undefined, premium: number | null | undefined): TermForm {
  const iso = (d: Date) => new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 10)
  const start = expiry ? new Date(asDate(expiry).getTime() + DAY) : new Date()
  const end = new Date(start); end.setFullYear(end.getFullYear() + 1); end.setDate(end.getDate() - 1)
  return { policyNumber: "", premiumAmount: premium != null ? String(premium) : "", sumInsured: sumInsured != null ? String(sumInsured) : "", startDate: iso(start), expiryDate: iso(end) }
}

const num = (s: string) => (s.trim() === "" ? null : Number(s))
export function termProblem(f: TermForm): string | null {
  if (!f.policyNumber.trim()) return "Enter the new policy number"
  const p = num(f.premiumAmount)
  if (p == null || !Number.isFinite(p) || p < 0) return "Enter the premium (0 or more)"
  const s = num(f.sumInsured)
  if (s != null && (!Number.isFinite(s) || s < 0)) return "The sum insured must be 0 or more"
  if (!f.startDate || !f.expiryDate) return "Enter both dates"
  if (f.expiryDate <= f.startDate) return "The end date must be after the start date"
  return null
}
export const termRequest = (f: TermForm) => ({ policyNumber: f.policyNumber.trim(), premiumAmount: num(f.premiumAmount), sumInsured: num(f.sumInsured), startDate: f.startDate, expiryDate: f.expiryDate })

export interface PolicyForm {
  policyNumber: string; insurerName: string; lineOfBusiness: string; assetType: string; assetReference: string; sumInsured: string; premiumAmount: string
  premiumFrequency: string; excessAmount: string; brokerOrInsurerContact: string; startDate: string; expiryDate: string; notes: string
}
export const emptyPolicy = (): PolicyForm => ({ policyNumber: "", insurerName: "", lineOfBusiness: "MOTOR", assetType: "", assetReference: "", sumInsured: "", premiumAmount: "", premiumFrequency: "MONTHLY", excessAmount: "", brokerOrInsurerContact: "", startDate: "", expiryDate: "", notes: "" })
export function policyProblem(f: PolicyForm, creating: boolean): string | null {
  if (creating && !f.policyNumber.trim()) return "Enter the policy number"
  if (!f.insurerName.trim()) return "Enter the insurer"
  const p = num(f.premiumAmount)
  if (p == null || !Number.isFinite(p) || p < 0) return "Enter the premium (0 or more)"
  for (const [label, v] of [["sum insured", f.sumInsured], ["excess", f.excessAmount]] as const) { const n = num(v); if (n != null && (!Number.isFinite(n) || n < 0)) return `The ${label} must be 0 or more` }
  if (!f.startDate || !f.expiryDate) return "Enter both dates"
  if (f.expiryDate <= f.startDate) return "The end date must be after the start date"
  return null
}
export function policyRequest(f: PolicyForm, creating: boolean) {
  const t = (s: string) => s.trim() || null
  return {
    ...(creating ? { policyNumber: f.policyNumber.trim(), lineOfBusiness: f.lineOfBusiness } : {}),
    insurerName: f.insurerName.trim(), assetType: t(f.assetType), assetReference: t(f.assetReference), sumInsured: num(f.sumInsured), premiumAmount: num(f.premiumAmount),
    premiumFrequency: f.premiumFrequency, excessAmount: num(f.excessAmount), brokerOrInsurerContact: t(f.brokerOrInsurerContact), startDate: f.startDate, expiryDate: f.expiryDate, notes: t(f.notes),
  }
}

/** Brokerage quote/edit form: pick a client and an insurer; dates and money may be left open while it is still a quote. */
export interface BrokerPolicyForm {
  clientId: string; insurerId: string; quoteReference: string; lineOfBusiness: string; assetType: string; assetReference: string; sumInsured: string; premiumAmount: string
  premiumFrequency: string; excessAmount: string; commissionRatePct: string; startDate: string; expiryDate: string; notes: string
}
export const emptyBrokerPolicy = (): BrokerPolicyForm => ({ clientId: "", insurerId: "", quoteReference: "", lineOfBusiness: "MOTOR", assetType: "", assetReference: "", sumInsured: "", premiumAmount: "", premiumFrequency: "MONTHLY", excessAmount: "", commissionRatePct: "", startDate: "", expiryDate: "", notes: "" })
export function brokerPolicyProblem(f: BrokerPolicyForm, creating: boolean): string | null {
  if (creating && !f.clientId) return "Choose the client"
  if (!f.insurerId) return "Choose the insurer"
  for (const [label, v] of [["premium", f.premiumAmount], ["sum insured", f.sumInsured], ["excess", f.excessAmount]] as const) { const n = num(v); if (n != null && (!Number.isFinite(n) || n < 0)) return `The ${label} must be 0 or more` }
  const c = num(f.commissionRatePct)
  if (c != null && (!Number.isFinite(c) || c < 0 || c > 100)) return "Commission must be between 0 and 100%"
  if (f.startDate && f.expiryDate && f.expiryDate <= f.startDate) return "The end date must be after the start date"
  return null
}
export function brokerPolicyRequest(f: BrokerPolicyForm, creating: boolean) {
  const t = (s: string) => s.trim() || null
  return {
    ...(creating ? { clientId: f.clientId, quoteReference: t(f.quoteReference) } : {}),
    insurerId: f.insurerId, lineOfBusiness: f.lineOfBusiness, assetType: t(f.assetType), assetReference: t(f.assetReference), sumInsured: num(f.sumInsured), premiumAmount: num(f.premiumAmount),
    premiumFrequency: f.premiumFrequency, excessAmount: num(f.excessAmount), commissionRatePct: num(f.commissionRatePct), startDate: t(f.startDate), expiryDate: t(f.expiryDate), notes: t(f.notes),
  }
}

export const looksLikeEmail = (s: string) => !s.trim() || /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(s.trim())
export interface ClientForm { clientName: string; clientType: string; registrationOrIdNumber: string; contactName: string; contactEmail: string; contactPhone: string; address: string; defaultCommissionRatePct: string; notes: string }
export const emptyClient = (): ClientForm => ({ clientName: "", clientType: "COMMERCIAL", registrationOrIdNumber: "", contactName: "", contactEmail: "", contactPhone: "", address: "", defaultCommissionRatePct: "", notes: "" })
export function clientProblem(f: ClientForm): string | null {
  if (!f.clientName.trim()) return "Enter the client's name"
  if (!looksLikeEmail(f.contactEmail)) return "That email address does not look right"
  const c = num(f.defaultCommissionRatePct)
  if (c != null && (!Number.isFinite(c) || c < 0 || c > 100)) return "Commission must be between 0 and 100%"
  return null
}
export const clientRequest = (f: ClientForm) => { const t = (s: string) => s.trim() || null; return { clientName: f.clientName.trim(), clientType: f.clientType, registrationOrIdNumber: t(f.registrationOrIdNumber), contactName: t(f.contactName), contactEmail: t(f.contactEmail), contactPhone: t(f.contactPhone), address: t(f.address), defaultCommissionRatePct: num(f.defaultCommissionRatePct), notes: t(f.notes) } }

export interface InsurerForm { name: string; contactName: string; contactEmail: string; contactPhone: string; notes: string }
export const emptyInsurer = (): InsurerForm => ({ name: "", contactName: "", contactEmail: "", contactPhone: "", notes: "" })
export function insurerProblem(f: InsurerForm): string | null {
  if (!f.name.trim()) return "Enter the insurer's name"
  if (!looksLikeEmail(f.contactEmail)) return "That email address does not look right"
  return null
}
export const insurerRequest = (f: InsurerForm) => { const t = (s: string) => s.trim() || null; return { name: f.name.trim(), contactName: t(f.contactName), contactEmail: t(f.contactEmail), contactPhone: t(f.contactPhone), notes: t(f.notes) } }

/** What is still owed on a commission invoice, and whether a payment of `amount` is allowed. */
export function paymentProblem(balance: number, amount: string): string | null {
  const n = Number(amount)
  if (amount.trim() === "" || !Number.isFinite(n) || n <= 0) return "Enter an amount above 0"
  if (n > balance + 0.005) return "That is more than the balance owing"
  return null
}

// ── Policy page: schedule of items, contacts, documents ─────────────────────────────────────────────────────────────
export const CONTACT_ROLES = [["BROKER", "Broker"], ["INSURER", "Insurer"], ["CLAIMS", "Claims line"], ["ASSESSOR", "Assessor"], ["OTHER", "Other"]] as const
export const DOC_TYPES = [["SCHEDULE", "Policy schedule"], ["CERTIFICATE", "Certificate"], ["INVOICE", "Invoice"], ["ENDORSEMENT", "Endorsement"], ["VALUATION", "Valuation"], ["OTHER", "Other"]] as const
export const MAX_FILE_MB = 15

export interface ItemForm { description: string; assetType: string; assetReference: string; sumInsured: string; notes: string; assetSource: string; assetId: string; assetName: string }
export const emptyItem = (): ItemForm => ({ description: "", assetType: "", assetReference: "", sumInsured: "", notes: "", assetSource: "", assetId: "", assetName: "" })
export function itemProblem(f: ItemForm): string | null {
  if (!f.description.trim()) return "Describe the item"
  const n = num(f.sumInsured)
  if (n != null && (!Number.isFinite(n) || n < 0)) return "The sum insured must be 0 or more"
  return null
}
export const itemRequest = (f: ItemForm) => { const t = (s: string) => s.trim() || null; return { description: f.description.trim(), assetType: t(f.assetType), assetReference: t(f.assetReference), sumInsured: num(f.sumInsured), notes: t(f.notes), assetSource: f.assetId ? f.assetSource : null, assetId: f.assetId || null } }

/** Compares the items' total to the policy's sum insured, so a schedule that does not add up is noticed. */
export function itemsTotalNote(items: { sumInsured: number | null }[], policySum: number | null | undefined): { total: number; text: string | null } {
  const priced = items.filter(i => i.sumInsured != null)
  const total = Math.round(priced.reduce((a, i) => a + (i.sumInsured ?? 0), 0) * 100) / 100
  if (priced.length === 0 || policySum == null) return { total, text: null }
  const diff = Math.round((total - policySum) * 100) / 100
  if (diff === 0) return { total, text: null }
  return { total, text: diff > 0 ? "The items add up to more than the policy's sum insured." : "The items add up to less than the policy's sum insured." }
}

export interface ContactForm { role: string; name: string; phone: string; email: string }
export const emptyContact = (): ContactForm => ({ role: "BROKER", name: "", phone: "", email: "" })
export function contactProblem(f: ContactForm): string | null {
  if (!f.name.trim()) return "Enter the contact's name"
  if (!looksLikeEmail(f.email)) return "That email address does not look right"
  return null
}
export const contactRequest = (f: ContactForm) => { const t = (s: string) => s.trim() || null; return { role: f.role, name: f.name.trim(), phone: t(f.phone), email: t(f.email) } }

export function fileProblem(file: { name: string; size: number } | null): string | null {
  if (!file) return "Choose a file"
  if (file.size === 0) return "That file is empty"
  if (file.size > MAX_FILE_MB * 1024 * 1024) return `The file is larger than ${MAX_FILE_MB} MB`
  if (!/\.(pdf|png|jpe?g|docx?|xlsx?)$/i.test(file.name)) return "Use a PDF, picture, Word or Excel file"
  return null
}
export const fileSize = (n: number) => n >= 1024 * 1024 ? `${(n / 1024 / 1024).toFixed(1)} MB` : `${Math.max(1, Math.round(n / 1024))} KB`

/** Overview helpers */
export interface OverviewEnding { daysLeft: number }
export const endingTone = (daysLeft: number): Tone => (daysLeft <= 14 ? "danger" : "warning")

// ── Cover gaps: which of our real assets are on a policy ────────────────────────────────────────────────────────────
export const COVER_STATE_LABEL: Record<string, string> = { COVERED: "Covered", LAPSED: "Policy lapsed", STARTS_LATER: "Starts later", NONE: "No cover" }
export const coverTone = (s: string): Tone => ({ COVERED: "success", LAPSED: "warning", STARTS_LATER: "info", NONE: "danger" } as Record<string, Tone>)[s] ?? "neutral"

export interface GapRowLite { state: string; excluded: boolean; assetType: string; acquiredOn: string | null }
const WORDS = ["No", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten"]
const NOUN: Record<string, [string, string]> = { VEHICLE: ["vehicle", "vehicles"], EQUIPMENT: ["machine", "machines"], PROPERTY: ["building", "buildings"] }
const count = (n: number) => (n < WORDS.length ? WORDS[n] : String(n))

/** The one-line message at the top of the cover-gap report. Assets without cover and bought this year come first, because those are the ones most likely to be a mistake. */
export function gapHeadline(rows: GapRowLite[], today = new Date()): string {
  const open = rows.filter(r => !r.excluded && (r.state === "NONE" || r.state === "LAPSED"))
  if (rows.length === 0) return "No vehicles, machines or buildings were found to check yet."
  if (open.length === 0) return "Every asset we know about is on a policy."
  const thisYear = open.filter(r => r.acquiredOn && new Date(r.acquiredOn + "T00:00:00").getFullYear() === today.getFullYear())
  const noun = (list: GapRowLite[]) => { const types = new Set(list.map(r => r.assetType)); const [one, many] = types.size === 1 ? (NOUN[[...types][0]] ?? ["asset", "assets"]) : ["asset", "assets"]; return list.length === 1 ? one : many }
  if (thisYear.length > 0) return `${count(thisYear.length)} ${noun(thisYear)} bought this year ${thisYear.length === 1 ? "is" : "are"} not on any policy.`
  return `${count(open.length)} ${noun(open)} ${open.length === 1 ? "is" : "are"} not on any policy.`
}

// ── Claims ──────────────────────────────────────────────────────────────────────────────────────────────────────────
export const CLAIM_TYPES = [["ACCIDENT", "Accident"], ["THEFT", "Theft"], ["FIRE", "Fire"], ["WEATHER", "Weather"], ["DAMAGE", "Damage"], ["LIABILITY", "Liability"], ["LOSS", "Loss"], ["OTHER", "Other"]] as const
export const CLAIM_DOC_TYPES = [["PHOTO", "Photo"], ["POLICE_REPORT", "Police report"], ["STATEMENT", "Statement"], ["QUOTE", "Repair quote"], ["INVOICE", "Invoice"], ["ASSESSOR_REPORT", "Assessor's report"], ["LETTER", "Letter or email"], ["OTHER", "Other"]] as const
export const CLAIM_STATUS_LABEL: Record<string, string> = {
  DRAFT: "Draft", REPORTED: "Reported", UNDER_REVIEW: "Under review", READY_TO_SUBMIT: "Ready to submit", SUBMITTED: "Submitted", ACKNOWLEDGED: "Acknowledged",
  ASSESSMENT: "Being assessed", DECISION_PENDING: "Waiting for decision", APPROVED: "Approved", PARTIALLY_APPROVED: "Partly approved", REJECTED: "Rejected",
  DISPUTED: "Disputed", SETTLED: "Settled", CLOSED: "Closed", WITHDRAWN: "Withdrawn", REOPENED: "Reopened",
}
export const claimTone = (s: string): Tone =>
  ({ DRAFT: "neutral", REPORTED: "info", UNDER_REVIEW: "info", READY_TO_SUBMIT: "warning", SUBMITTED: "info", ACKNOWLEDGED: "info", ASSESSMENT: "info", DECISION_PENDING: "warning",
     APPROVED: "success", PARTIALLY_APPROVED: "warning", REJECTED: "danger", DISPUTED: "danger", SETTLED: "success", CLOSED: "neutral", WITHDRAWN: "neutral", REOPENED: "warning" } as Record<string, Tone>)[s] ?? "neutral"
export const isClaimOpen = (s: string) => s !== "CLOSED" && s !== "WITHDRAWN"

/** The stages shown in the progress bar, in order. A claim sits on exactly one. */
export const CLAIM_STAGES = ["Reported", "Review", "Ready", "Submitted", "Acknowledged", "Assessment", "Decision", "Outcome", "Settled", "Closed"] as const
export function claimStage(status: string): number {
  switch (status) {
    case "DRAFT": return -1
    case "REPORTED": return 0
    case "UNDER_REVIEW": return 1
    case "READY_TO_SUBMIT": case "REOPENED": return 2
    case "SUBMITTED": return 3
    case "ACKNOWLEDGED": return 4
    case "ASSESSMENT": return 5
    case "DECISION_PENDING": return 6
    case "APPROVED": case "PARTIALLY_APPROVED": case "REJECTED": case "DISPUTED": return 7
    case "SETTLED": return 8
    case "CLOSED": return 9
    default: return -1 // WITHDRAWN: off the main path
  }
}

export const ATTENTION_TEXT: Record<string, { text: string; tone: Tone }> = {
  SUBMIT_OVERDUE: { text: "Notify-by date has passed", tone: "danger" },
  SUBMIT_SOON: { text: "Notify-by date is close", tone: "warning" },
  ACTION_DUE: { text: "Follow-up due", tone: "warning" },
}

export interface StepForm {
  insurerReference: string; submittedOn: string; submittedAmount: string; assessorName: string; assessorContact: string; decisionOn: string; approvedAmount: string
  excessAmount: string; settlementAmount: string; settledOn: string; repairCost: string; recoveryAmount: string; reason: string; note: string
}
export const emptyStep = (): StepForm => ({ insurerReference: "", submittedOn: "", submittedAmount: "", assessorName: "", assessorContact: "", decisionOn: "", approvedAmount: "", excessAmount: "", settlementAmount: "", settledOn: "", repairCost: "", recoveryAmount: "", reason: "", note: "" })

/** Which boxes the dialog for moving to this status shows. */
export function stepFields(to: string): (keyof StepForm)[] {
  switch (to) {
    case "SUBMITTED": return ["submittedOn", "submittedAmount", "insurerReference"]
    case "ACKNOWLEDGED": return ["insurerReference"]
    case "ASSESSMENT": return ["assessorName", "assessorContact"]
    case "APPROVED": return ["decisionOn", "approvedAmount", "excessAmount", "reason"]
    case "PARTIALLY_APPROVED": return ["decisionOn", "approvedAmount", "excessAmount", "reason"]
    case "REJECTED": return ["decisionOn", "reason"]
    case "DISPUTED": return ["reason"]
    case "SETTLED": return ["settlementAmount", "settledOn", "repairCost", "recoveryAmount"]
    case "CLOSED": return ["note"]
    case "WITHDRAWN": case "REOPENED": return ["reason"]
    default: return ["note"]
  }
}

/** What the insurer pays after the excess, never below zero. */
export const netSettlement = (approved: number | null | undefined, excess: number | null | undefined) => Math.max(0, Math.round(((approved ?? 0) - (excess ?? 0)) * 100) / 100)

/** Mirrors the server's checks so the reason shows before the button is pressed. */
export function stepProblem(to: string, f: StepForm, claim: { insurerReference: string | null; submittedAmount: number | null; approvedAmount: number | null }): string | null {
  const n = (s: string) => num(s)
  for (const k of ["submittedAmount", "approvedAmount", "excessAmount", "settlementAmount", "repairCost", "recoveryAmount"] as const) {
    const v = n(f[k]); if (v != null && (!Number.isFinite(v) || v < 0)) return "Amounts cannot be negative"
  }
  const hasRef = !!f.insurerReference.trim() || !!claim.insurerReference
  switch (to) {
    case "SUBMITTED": { const v = n(f.submittedAmount); return v == null || !(v > 0) ? "Enter the amount claimed" : null }
    case "ACKNOWLEDGED": return hasRef ? null : "Enter the insurer's claim reference"
    case "APPROVED": { const v = n(f.approvedAmount); return v == null || !(v > 0) ? "Enter the amount the insurer approved" : null }
    case "PARTIALLY_APPROVED": {
      const v = n(f.approvedAmount)
      if (v == null || !(v > 0)) return "Enter the amount the insurer approved"
      if (claim.submittedAmount != null && v >= claim.submittedAmount) return "A partial approval must be less than the amount claimed"
      return f.reason.trim() ? null : "Record the insurer's reason"
    }
    case "REJECTED": return f.reason.trim() ? null : "Record the insurer's reason"
    case "DISPUTED": return f.reason.trim() ? null : "Say what you are disputing"
    case "SETTLED": return claim.approvedAmount == null ? "Record the approval before settling" : null
    case "CLOSED": return f.note.trim() || f.reason.trim() ? null : "Add a closing note"
    case "WITHDRAWN": case "REOPENED": return f.reason.trim() ? null : "Give a reason"
    default: return null
  }
}
export function stepRequest(to: string, f: StepForm) {
  const t = (s: string) => s.trim() || null
  return {
    to, insurerReference: t(f.insurerReference), submittedOn: t(f.submittedOn), submittedAmount: num(f.submittedAmount), assessorName: t(f.assessorName), assessorContact: t(f.assessorContact),
    decisionOn: t(f.decisionOn), approvedAmount: num(f.approvedAmount), excessAmount: num(f.excessAmount), settlementAmount: num(f.settlementAmount), settledOn: t(f.settledOn),
    repairCost: num(f.repairCost), recoveryAmount: num(f.recoveryAmount), reason: t(f.reason), note: t(f.note),
  }
}

export interface ClaimForm { policyId: string; incidentType: string; incidentDate: string; location: string; description: string; estimatedLoss: string; notifyBy: string }
export const emptyClaim = (policyId = ""): ClaimForm => ({ policyId, incidentType: "ACCIDENT", incidentDate: "", location: "", description: "", estimatedLoss: "", notifyBy: "" })
export function claimProblem(f: ClaimForm, today = new Date()): string | null {
  if (!f.policyId) return "Choose the policy"
  if (!f.incidentDate) return "Enter the date of the incident"
  const t = new Date(today.getTime() - today.getTimezoneOffset() * 60000).toISOString().slice(0, 10)
  if (f.incidentDate > t) return "The incident date cannot be in the future"
  if (!f.description.trim()) return "Say what happened"
  const v = num(f.estimatedLoss); if (v != null && (!Number.isFinite(v) || v < 0)) return "The estimated loss must be 0 or more"
  if (f.notifyBy && f.notifyBy < f.incidentDate) return "The notify-by date cannot be before the incident"
  return null
}
export const claimRequest = (f: ClaimForm, draft: boolean, assets: { assetSource: string | null; assetId: string | null; assetName: string }[]) => {
  const t = (s: string) => s.trim() || null
  return { policyId: f.policyId, incidentType: f.incidentType, incidentDate: f.incidentDate, location: t(f.location), description: f.description.trim(), estimatedLoss: num(f.estimatedLoss), notifyBy: t(f.notifyBy), draft, assets }
}

// ── Premium calendar and yearly sum-insured review ────────────────────────────────────────────────────────────────────
export const PREMIUM_STATE_LABEL: Record<string, string> = { PAID: "Paid", CANCELLED: "Cancelled", OVERDUE: "Overdue", DUE_SOON: "Due soon", UPCOMING: "Coming up" }
export const premiumTone = (s: string): Tone => ({ PAID: "success", CANCELLED: "neutral", OVERDUE: "danger", DUE_SOON: "warning", UPCOMING: "info" } as Record<string, Tone>)[s] ?? "neutral"

/** "December 2026" heading for a due date, so the calendar reads month by month. */
export const monthHeading = (iso: string) => new Date(iso.slice(0, 7) + "-01T00:00:00").toLocaleDateString("en-ZA", { month: "long", year: "numeric" })
export function groupByMonth<T extends { dueDate: string }>(rows: T[]): { month: string; rows: T[]; }[] {
  const out: { month: string; rows: T[] }[] = []
  for (const r of rows) {
    const m = monthHeading(r.dueDate)
    const last = out[out.length - 1]
    if (last && last.month === m) last.rows.push(r); else out.push({ month: m, rows: [r] })
  }
  return out
}
export const overdueText = (days: number) => (days <= 0 ? "" : days === 1 ? "1 day late" : `${days} days late`)

export interface PayForm { paidOn: string; paidAmount: string; reference: string }
export const payDefaults = (amount: number, today = new Date()): PayForm => ({ paidOn: new Date(today.getTime() - today.getTimezoneOffset() * 60000).toISOString().slice(0, 10), paidAmount: String(amount), reference: "" })
export function payProblem(f: PayForm, today = new Date()): string | null {
  if (!f.paidOn) return "Enter the date it was paid"
  const t = new Date(today.getTime() - today.getTimezoneOffset() * 60000).toISOString().slice(0, 10)
  if (f.paidOn > t) return "The payment date cannot be in the future"
  const v = num(f.paidAmount)
  if (v == null || !(v > 0)) return "Enter the amount paid"
  return null
}
export const payRequest = (f: PayForm) => ({ paidOn: f.paidOn, paidAmount: num(f.paidAmount), reference: f.reference.trim() || null })

export const REVIEW_SOURCES = [["ESTIMATE", "My own estimate"], ["VALUATION", "Professional valuation"], ["QUOTE", "Replacement quote"], ["INSURER", "Insurer's figure"]] as const
export const REVIEW_STATE_LABEL: Record<string, string> = { OVERDUE: "Review overdue", DUE_SOON: "Review due soon", OK: "Up to date" }
export const reviewTone = (s: string): Tone => ({ OVERDUE: "danger", DUE_SOON: "warning", OK: "success" } as Record<string, Tone>)[s] ?? "neutral"
export const UNDER_INSURED_BELOW_PCT = 90

export interface ReviewForm { reviewedOn: string; replacementCost: string; newSumInsured: string; source: string; note: string }
export const emptyReview = (sumInsured: number | null, today = new Date()): ReviewForm => ({ reviewedOn: new Date(today.getTime() - today.getTimezoneOffset() * 60000).toISOString().slice(0, 10), replacementCost: "", newSumInsured: sumInsured == null ? "" : String(sumInsured), source: "ESTIMATE", note: "" })
export function reviewProblem(f: ReviewForm, today = new Date()): string | null {
  if (!f.reviewedOn) return "Enter the review date"
  const t = new Date(today.getTime() - today.getTimezoneOffset() * 60000).toISOString().slice(0, 10)
  if (f.reviewedOn > t) return "The review date cannot be in the future"
  const r = num(f.replacementCost); if (r == null || !(r > 0)) return "Enter what it would cost to replace"
  const n = num(f.newSumInsured); if (n != null && !(n > 0)) return "The new sum insured must be more than zero"
  return null
}
/** The sum insured is only sent when it really changes. */
export const reviewRequest = (f: ReviewForm, currentSum: number | null) => {
  const n = num(f.newSumInsured)
  return { reviewedOn: f.reviewedOn, replacementCost: num(f.replacementCost), newSumInsured: n != null && n !== currentSum ? n : null, source: f.source, note: f.note.trim() || null }
}
/** Plain words for how well the sum matches the replacement cost. */
export function coverNote(sum: number | null | undefined, replacement: number | null | undefined): { text: string; tone: Tone } | null {
  if (sum == null || replacement == null || !(replacement > 0)) return null
  const pct = Math.round((sum * 100) / replacement)
  if (pct < UNDER_INSURED_BELOW_PCT) return { text: `Insured for ${pct}% of replacement cost. The insurer may pay less on a claim.`, tone: "danger" }
  if (pct > 120) return { text: `Insured for ${pct}% of replacement cost. You may be paying for more cover than you need.`, tone: "info" }
  return { text: `Insured for ${pct}% of replacement cost.`, tone: "success" }
}

// ── Settings and access ────────────────────────────────────────────────────────────────────────────────────────────
export const scopeText = (lines: readonly string[]) => lines.length === 0 ? "All types of cover" : LINES.filter(([v]) => lines.includes(v)).map(([, l]) => l).join(", ")
export const toggleLine = (lines: readonly string[], line: string) => (lines.includes(line) ? lines.filter(l => l !== line) : [...lines, line])
export function settingsProblem(over: string): string | null {
  if (over.trim() === "") return null
  const v = Number(over)
  return !Number.isFinite(v) || v < 0 ? "The amount must be 0 or more" : null
}
export const settingsRequest = (on: boolean, over: string, approveCancel = false, approveLowerSum = false) =>
  ({ separateSettlement: on, settlementApprovalOver: on && over.trim() !== "" ? Number(over) : null, approveCancel, approveLowerSum })
/** True when a failed request was refused because the user's access is limited. */
export const isScopeRefusal = (e: unknown) => (e as { response?: { status?: number } } | null)?.response?.status === 403
export const SCOPE_NOTICE = "Your access is limited to some types of cover, so the figures for all cover are not shown. Use Policies, Claims and Premium calendar."

// ── PDFs ───────────────────────────────────────────────────────────────────────────────────────────────────────────
/** Proof of cover is only for cover in force today; the server checks again. */
export function canProveCover(status: string, start: string, expiry: string, today = new Date()): boolean {
  const t = new Date(today.getTime() - today.getTimezoneOffset() * 60000).toISOString().slice(0, 10)
  return status === "ACTIVE" && start <= t && expiry >= t
}
export const canCompareRenewal = (status: string, renewalOfPolicyId: string | null) => renewalOfPolicyId != null || status === "RENEWED"

// ── Approvals (cancel a policy, lower a sum insured) ──────────────────────────────────────────────────────────────
export const APPROVAL_STATUS_LABEL: Record<string, string> = { PENDING: "Waiting", APPROVED: "Approved", REJECTED: "Refused", WITHDRAWN: "Withdrawn" }
export const approvalTone = (s: string): Tone => ({ PENDING: "warning", APPROVED: "success", REJECTED: "danger", WITHDRAWN: "neutral" } as Record<string, Tone>)[s] ?? "neutral"
/** A refusal must say why, so the person who asked knows. */
export const refuseProblem = (note: string) => note.trim().length < 3 ? "Say why you are refusing this" : null
/** What the person who decides is shown about who asked, in plain words. */
export function approvalWho(a: { mine: boolean; canDecide: boolean; status: string; requestedName: string | null }): string {
  if (a.status !== "PENDING") return ""
  if (a.mine && !a.canDecide) return "You asked for this. Another approver must decide."
  if (a.mine && a.canDecide) return "You asked for this and nobody else can approve it, so you may. This is noted in the audit trail."
  return a.requestedName ? `Asked by ${a.requestedName}` : "Asked by someone"
}
/** The policy changed from the edit window: 202 means it was sent for approval instead of being made. */
export const wasSentForApproval = (r: unknown) => (r as { status?: number } | null)?.status === 202

// ── Contractor and supplier certificates ───────────────────────────────────────────────────────────────────────────
export const CERT_TYPES = [["PUBLIC_LIABILITY", "Public liability"], ["COID", "Workers' compensation (COID)"], ["PROFESSIONAL_INDEMNITY", "Professional indemnity"], ["CONTRACT_WORKS", "Contract works"], ["MOTOR", "Motor"], ["OTHER", "Other"]] as const
export const CERT_STATE_LABEL: Record<string, string> = { VALID: "Valid", EXPIRING: "Ending soon", EXPIRED: "Expired" }
export const certTone = (s: string): Tone => ({ VALID: "success", EXPIRING: "warning", EXPIRED: "danger" } as Record<string, Tone>)[s] ?? "neutral"
export const certDaysText = (d: number | null): string => d == null ? "" : d < 0 ? `Ended ${-d} day${d === -1 ? "" : "s"} ago` : d === 0 ? "Ends today" : `${d} day${d === 1 ? "" : "s"} left`
export interface CertForm { contractorName: string; contact: string; certType: string; insurerName: string; policyNumber: string; coverAmount: string; validFrom: string; expiryDate: string; notes: string; linkType: string; linkLabel: string }
export const LINK_TYPES = [["PROJECT", "Project"], ["CONTRACT", "Contract"]] as const
export const emptyCert = (): CertForm => ({ contractorName: "", contact: "", certType: "PUBLIC_LIABILITY", insurerName: "", policyNumber: "", coverAmount: "", validFrom: "", expiryDate: "", notes: "", linkType: "", linkLabel: "" })
export function certProblem(f: CertForm): string | null {
  if (!f.contractorName.trim()) return "Enter the contractor or supplier's name"
  if (!f.expiryDate) return "Enter the date the cover ends"
  if (f.coverAmount.trim() !== "" && !(Number(f.coverAmount) >= 0)) return "The cover amount must be 0 or more"
  if (f.validFrom && f.expiryDate < f.validFrom) return "The cover cannot end before it starts"
  if (f.linkLabel.trim() && !f.linkType) return "Choose whether this is for a project or a contract"
  if (f.linkType && !f.linkLabel.trim()) return `Say which ${f.linkType.toLowerCase()} this is for`
  return null
}
const orNull = (v: string) => (v.trim() === "" ? null : v.trim())
export const certRequest = (f: CertForm) => ({
  contractorName: f.contractorName.trim(), contact: orNull(f.contact), certType: f.certType, insurerName: orNull(f.insurerName), policyNumber: orNull(f.policyNumber),
  coverAmount: f.coverAmount.trim() === "" ? null : Number(f.coverAmount), validFrom: f.validFrom || null, expiryDate: f.expiryDate, notes: orNull(f.notes),
  linkType: f.linkLabel.trim() ? f.linkType || null : null, linkLabel: orNull(f.linkLabel),
})

// ── Posting premium payments to Accounts ───────────────────────────────────────────────────────────────────────────
export const POSTING_LABEL: Record<string, string> = { POSTED: "In Accounts", WAITING: "Journal waiting", FAILED: "Not posted" }
export const postingTone = (s: string | null | undefined): Tone => ({ POSTED: "success", WAITING: "warning", FAILED: "danger" } as Record<string, Tone>)[s ?? ""] ?? "neutral"
/** Both accounts are needed once posting is switched on. */
export function postingProblem(on: boolean, expenseId: string, bankId: string, spread = false, prepaidId = ""): string | null {
  if (spread && !on) return "Spreading needs posting to Accounts to be switched on first"
  if (!on) return null
  if (!expenseId) return "Choose the expense account premiums are charged to"
  if (!bankId) return "Choose the bank account premiums are paid from"
  if (spread && !prepaidId) return "Choose the prepaid account that holds premiums paid in advance"
  return null
}
export const postingRequest = (on: boolean, expenseId: string, bankId: string, spread = false, prepaidId = "") =>
  ({ postToAccounts: on, expenseAccountId: expenseId || null, bankAccountId: bankId || null, spreadPremiums: on && spread, prepaidAccountId: on && spread ? prepaidId || null : null })
/** "Spread over 12 months, 3 moved to expense" for a prepaid premium; empty otherwise. */
export const spreadLine = (months: number, released: number) => months <= 0 ? "" : `Spread over ${months} months, ${released} moved to expense`
/** One line under a paid premium about where it stands in Accounts. Empty when posting was never tried. */
export function postingLine(i: { postingStatus: string | null; journalNumber: string | null; postingNote: string | null }): string {
  if (!i.postingStatus) return ""
  if (i.postingStatus === "POSTED") return `In Accounts${i.journalNumber ? ` as ${i.journalNumber}` : ""}`
  return i.postingNote ?? POSTING_LABEL[i.postingStatus] ?? ""
}

// ── Emailing a PDF ──────────────────────────────────────────────────────────────────────────────────────────────────
/** One address only; the server checks again. */
export function mailProblem(to: string, message: string): string | null {
  const a = to.trim()
  if (!a) return "Enter the email address to send it to"
  if (a.length > 254 || !/^[^@\s,;<>"]+@[^@\s,;<>"]+\.[^@\s,;<>"]+$/.test(a)) return "Enter one valid email address"
  if (message.length > 1000) return "The message is too long (1000 letters at most)"
  return null
}
export const mailRequest = (to: string, message: string) => ({ to: to.trim(), message: message.trim() || null })

/** Entities offered on the policy form: none, unless the company has set up legal entities. */
export const entityOptions = (list: { id: string; name: string }[] | undefined): [string, string][] => (list ?? []).map(e => [e.id, e.name])

/** Words for who a person sees, by entity. */
export function entityScopeText(ids: string[]): string { return ids.length === 0 ? "All entities" : `${ids.length} ${ids.length === 1 ? "entity" : "entities"}` }

/** A person limited to entities must choose one of theirs for a new policy. */
export function entityProblem(entityId: string, options: [string, string][], limited: boolean): string | null {
  if (options.length === 0) return null
  if (limited && !entityId) return "Choose the entity this policy belongs to"
  return null
}

// ── Broker private links ────────────────────────────────────────────────────

export const BROKER_DAYS: [string, string][] = [["7", "7 days"], ["30", "30 days"], ["90", "90 days"]]
export const BROKER_STATE_LABEL: Record<string, string> = { ACTIVE: "Active", EXPIRED: "Expired", REVOKED: "Switched off" }

export function brokerLinkProblem(label: string, email: string): string | null {
  if (!label.trim()) return "Give the link a name, for example the broker's company"
  if (email.trim() && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email.trim())) return "That email address does not look right"
  return null
}
export const brokerLinkRequest = (label: string, email: string, days: string, canWrite: boolean, entityId: string) =>
  ({ label: label.trim(), brokerEmail: email.trim() || null, days: Number(days), canWrite, legalEntityId: entityId || null })

/** The full address a broker opens, from the page address of this site and the path the server returns once. */
export const brokerLinkUrl = (origin: string, path: string) => `${origin.replace(/\/+$/, "")}${path}`

export function brokerNoteProblem(text: string): string | null {
  if (!text.trim()) return "Write a note first"
  if (text.trim().length > 1000) return "The note is too long (1000 characters at most)"
  return null
}
