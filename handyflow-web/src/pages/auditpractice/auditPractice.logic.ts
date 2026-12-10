// Plain rules for the Audit Practice screens. The server checks again; these only save a round trip.
export const FIRM_ROLES: { value: string; label: string }[] = [
  ["FIRM_OWNER", "Firm owner"], ["FIRM_ADMINISTRATOR", "Firm administrator"], ["MANAGING_PARTNER", "Managing partner"],
  ["QUALITY_MANAGEMENT_PARTNER", "Quality management partner"], ["ENGAGEMENT_PARTNER", "Engagement partner"], ["ENGAGEMENT_MANAGER", "Engagement manager"],
  ["AUDIT_SUPERVISOR", "Audit supervisor"], ["SENIOR_AUDITOR", "Senior auditor"], ["AUDIT_ASSOCIATE", "Audit associate"],
  ["INDEPENDENT_REVIEWER", "Independent reviewer"], ["TECHNICAL_SPECIALIST", "Technical specialist"], ["IT_AUDIT_SPECIALIST", "IT audit specialist"],
  ["TAX_SPECIALIST", "Tax specialist"], ["DATA_ANALYST", "Data analyst"], ["ENGAGEMENT_ADMINISTRATOR", "Engagement administrator"], ["READ_ONLY_INSPECTOR", "Read-only inspector"],
].map(([value, label]) => ({ value, label }))

export const ENTITY_TYPES = ["COMPANY", "TRUST", "NPO", "PARTNERSHIP", "SOLE_PROPRIETOR", "OTHER"]

export const roleLabel = (r: string) => FIRM_ROLES.find(x => x.value === r)?.label ?? r

export function nameProblem(what: string, name: string, max = 200): string | null {
  const n = name.trim()
  if (!n) return `Enter a ${what} name.`
  if (n.length > max) return `The ${what} name is too long (${max} characters at most).`
  return null
}

export function emailProblem(email: string): string | null {
  const e = email.trim()
  if (!e) return null
  return /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(e) ? null : "That email address does not look right."
}

/** Entities a given entity may sit under: its client's other entities, never itself or anything below it. */
export function parentChoices<T extends { id: string; parentEntityId: string | null }>(entities: T[], entityId: string | null): T[] {
  if (!entityId) return entities
  const below = new Set<string>([entityId])
  let grew = true
  while (grew) {
    grew = false
    for (const e of entities) if (e.parentEntityId && below.has(e.parentEntityId) && !below.has(e.id)) { below.add(e.id); grew = true }
  }
  return entities.filter(e => !below.has(e.id))
}

// ---- engagements ----
export const ENGAGEMENT_TYPES: { value: string; label: string }[] = [
  { value: "AUDIT", label: "Audit" }, { value: "REVIEW", label: "Review" },
  { value: "AGREED_UPON_PROCEDURES", label: "Agreed-upon procedures" }, { value: "OTHER_ASSURANCE", label: "Other assurance" },
]
export const STATUS_LABELS: Record<string, string> = {
  PROPOSAL: "Proposal", ACCEPTANCE_PENDING: "Waiting for acceptance decision", ACCEPTED: "Accepted", DECLINED: "Declined", PLANNING: "Planning",
  FIELDWORK: "Fieldwork", REVIEW: "Review", REPORTING: "Reporting", COMPLETED: "Completed", ARCHIVED: "Archived",
}
export const statusLabel = (s: string) => STATUS_LABELS[s] ?? s

/** The moves the status buttons offer. Acceptance moves come only from the acceptance decision. */
const NEXT: Record<string, string[]> = {
  ACCEPTED: ["PLANNING"], PLANNING: ["FIELDWORK"], FIELDWORK: ["REVIEW"], REVIEW: ["REPORTING", "FIELDWORK"], REPORTING: ["COMPLETED", "REVIEW"], COMPLETED: ["ARCHIVED"],
}
export const nextStatuses = (s: string): string[] => NEXT[s] ?? []

export const TEAM_ROLES: { value: string; label: string }[] = [
  { value: "PARTNER", label: "Engagement partner" }, { value: "MANAGER", label: "Manager" }, { value: "SUPERVISOR", label: "Supervisor" },
  { value: "SENIOR", label: "Senior" }, { value: "ASSOCIATE", label: "Associate" }, { value: "SPECIALIST", label: "Specialist" }, { value: "QUALITY_REVIEWER", label: "Quality reviewer" },
]
const TEAM_ROLE_FIRM_ROLES: Record<string, string[]> = {
  PARTNER: ["ENGAGEMENT_PARTNER", "MANAGING_PARTNER"], MANAGER: ["ENGAGEMENT_MANAGER"], SUPERVISOR: ["AUDIT_SUPERVISOR"], SENIOR: ["SENIOR_AUDITOR"],
  ASSOCIATE: ["AUDIT_ASSOCIATE"], SPECIALIST: ["TECHNICAL_SPECIALIST", "IT_AUDIT_SPECIALIST", "TAX_SPECIALIST", "DATA_ANALYST"],
  QUALITY_REVIEWER: ["INDEPENDENT_REVIEWER", "QUALITY_MANAGEMENT_PARTNER"],
}
/** The team places a person with this firm role may take (the server checks again). */
export const teamRolesFor = (firmRole: string) => TEAM_ROLES.filter(r => TEAM_ROLE_FIRM_ROLES[r.value].includes(firmRole))
export const teamRoleLabel = (r: string) => TEAM_ROLES.find(x => x.value === r)?.label ?? r

export function periodProblem(start: string, end: string): string | null {
  if (!start || !end) return "Give the period start and end."
  return end < start ? "The period cannot end before it starts." : null
}

/** One word for where a team member's independence stands. */
export function independenceState(status: string | null, resolution: string | null): "NOT_DECLARED" | "CLEARED" | "OPEN_THREAT" {
  if (!status) return "NOT_DECLARED"
  return status === "INDEPENDENT" || resolution === "ACCEPTED_WITH_SAFEGUARDS" ? "CLEARED" : "OPEN_THREAT"
}

// ---- engagement letters, time and budget ----
export const LETTER_STATUS: Record<string, string> = { DRAFT: "Draft", ISSUED: "Issued, waiting for the client's signature", SIGNED: "Signed", SUPERSEDED: "Replaced by a later version" }
export const letterStatusLabel = (s: string) => LETTER_STATUS[s] ?? s
/** Only the newest open letter (draft or issued) is acted on. */
export const canEditLetter = (status: string) => status === "DRAFT"

export function hoursProblem(h: string): string | null {
  const n = Number(h)
  if (!h.trim() || Number.isNaN(n) || n <= 0) return "Hours must be more than zero."
  if (n > 24) return "A day has at most 24 hours."
  if (!/^\d+(\.\d{1,2})?$/.test(h.trim())) return "Use at most two decimals."
  return null
}

export function usedLabel(used: number, budget: number | null): string {
  if (budget == null || budget <= 0) return `${used} hours logged, no budget set`
  const pct = Math.round((used / budget) * 100)
  return `${used} of ${budget} hours (${pct}%)${pct > 100 ? ", over budget" : ""}`
}

// ---- roll-forward ----
/** Bumps each four-digit year in a name ("FY2025 audit" becomes "FY2026 audit"). */
export const nextName = (name: string) => name.replace(/(?<!\d)(19|20)\d{2}(?!\d)/g, y => String(Number(y) + 1))

/** One year on for an ISO date; a month end stays a month end (28 Feb 2026 becomes 28 Feb 2027, 28 Feb 2027 becomes 29 Feb 2028). */
export function nextYearIso(iso: string): string {
  const [y, m, d] = iso.split("-").map(Number)
  const lastDay = d === new Date(Date.UTC(y, m, 0)).getUTCDate()
  const ny = y + 1
  const nd = lastDay ? new Date(Date.UTC(ny, m, 0)).getUTCDate() : d
  return `${ny}-${String(m).padStart(2, "0")}-${String(nd).padStart(2, "0")}`
}

/** The day after an ISO date. */
export function dayAfterIso(iso: string): string {
  const t = new Date(iso + "T00:00:00Z"); t.setUTCDate(t.getUTCDate() + 1)
  return t.toISOString().slice(0, 10)
}

export const canRollForward = (status: string) => status === "COMPLETED" || status === "ARCHIVED"

// ---- methodology library ----
export const ASSERTIONS: { value: string; label: string }[] = [
  ["EXISTENCE", "Existence"], ["OCCURRENCE", "Occurrence"], ["COMPLETENESS", "Completeness"], ["ACCURACY", "Accuracy"], ["VALUATION", "Valuation"],
  ["RIGHTS_AND_OBLIGATIONS", "Rights and obligations"], ["CUT_OFF", "Cut-off"], ["CLASSIFICATION", "Classification"], ["PRESENTATION", "Presentation"],
].map(([value, label]) => ({ value, label }))
export const TEST_TYPES: { value: string; label: string }[] = [
  ["INQUIRY", "Inquiry"], ["OBSERVATION", "Observation"], ["INSPECTION", "Inspection"], ["RECALCULATION", "Recalculation"], ["REPERFORMANCE", "Reperformance"],
  ["ANALYTICAL", "Analytical procedure"], ["CONFIRMATION", "Confirmation"], ["OTHER", "Other"],
].map(([value, label]) => ({ value, label }))
export const assertionLabel = (a: string | null) => ASSERTIONS.find(x => x.value === a)?.label ?? ""
export const testTypeLabel = (a: string | null) => TEST_TYPES.find(x => x.value === a)?.label ?? ""
export const KIND_LABEL: Record<string, string> = { PROGRAMME: "Audit programme", WORKPAPER: "Workpaper template" }
export const VERSION_STATUS: Record<string, string> = { DRAFT: "Draft", PUBLISHED: "Published", RETIRED: "Replaced by a later version" }

/** What the publish button needs, in words; null when the draft is ready. (The server checks again, and a second person must publish.) */
export function publishReadiness(kind: string, procedureCount: number, body: string | null): string | null {
  if (kind === "PROGRAMME") return procedureCount > 0 ? null : "Add at least one procedure before publishing."
  return body && body.trim() ? null : "Write the template text before publishing."
}

// ---- planning: materiality and risks ----
export const BENCHMARKS: { value: string; label: string }[] = [
  ["REVENUE", "Revenue"], ["PROFIT_BEFORE_TAX", "Profit before tax"], ["TOTAL_ASSETS", "Total assets"], ["EQUITY", "Equity"], ["TOTAL_EXPENSES", "Total expenses"], ["OTHER", "Other"],
].map(([value, label]) => ({ value, label }))
export const benchmarkLabel = (b: string) => BENCHMARKS.find(x => x.value === b)?.label ?? b
export const LEVEL_LABEL: Record<string, string> = { LOW: "Low", MEDIUM: "Medium", HIGH: "High" }
const rank = (l: string) => (l === "HIGH" ? 3 : l === "MEDIUM" ? 2 : 1)
export const suggestedLevel = (inherent: string, control: string) => (rank(inherent) >= rank(control) ? inherent : control)

/** The same arithmetic the server does, so the figures can be previewed before saving. Cents, half up. */
export function computeMateriality(amount: number, benchPct: number, perfPct: number, trivialPct: number) {
  const r = (x: number) => Math.round((x + Number.EPSILON) * 100) / 100
  const overall = r((amount * benchPct) / 100)
  return { overall, performance: r((overall * perfPct) / 100), trivial: r((overall * trivialPct) / 100) }
}
export function materialityProblem(amount: number, benchPct: number, perfPct: number, trivialPct: number, rationale: string): string | null {
  if (!(amount > 0)) return "Enter the benchmark amount."
  for (const [p, what] of [[benchPct, "benchmark"], [perfPct, "performance materiality"], [trivialPct, "clearly trivial"]] as const)
    if (!(p > 0 && p <= 100)) return `The ${what} percentage must be above 0 and at most 100.`
  if (!rationale.trim()) return "Record why this benchmark and these percentages were chosen."
  return null
}
export function riskProblem(area: string, inherent: string, control: string, finalLevel: string, reason: string): string | null {
  if (!area.trim()) return "Name the area or account at risk."
  if (!inherent || !control) return "Rate the inherent and the control risk."
  if (finalLevel && finalLevel !== suggestedLevel(inherent, control) && !reason.trim()) return "The final rating differs from the suggested one; record the reason."
  return null
}
export const money = (n: number) => n.toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })

// ---- engagement programme ----
export const STEP_STATUS: Record<string, string> = { NOT_STARTED: "Not started", IN_PROGRESS: "In progress", DONE: "Done", NOT_APPLICABLE: "Not applicable" }
export function stepProblem(status: string, conclusion: string, naReason: string): string | null {
  if (status === "DONE" && !conclusion.trim()) return "Record the conclusion before marking a step done."
  if (status === "NOT_APPLICABLE" && !naReason.trim()) return "Record why the step does not apply."
  return null
}
export function progressLabel(steps: { status: string }[]): string {
  const applicable = steps.filter(s => s.status !== "NOT_APPLICABLE")
  const done = applicable.filter(s => s.status === "DONE").length
  return `${done} of ${applicable.length} done`
}

// ---- account map ----
export function accountProblem(code: string, name: string, caption: string, inScope: boolean, reason: string): string | null {
  if (!code.trim()) return "Enter the account code."
  if (!name.trim()) return "Enter the account name."
  if (!caption.trim()) return "Enter the statement line."
  if (!inScope && !reason.trim()) return "Record why this account is out of scope."
  return null
}
export function importNote(r: { added: number; skippedExisting: number; problems: string[] }): string {
  const parts = [`${r.added} added`]
  if (r.skippedExisting) parts.push(`${r.skippedExisting} already on the engagement`)
  if (r.problems?.length) parts.push(`${r.problems.length} not read: ${r.problems.slice(0, 3).join("; ")}${r.problems.length > 3 ? "..." : ""}`)
  return parts.join(", ") + "."
}

// ---- client requests (PBC) and evidence ----
export const PBC_STATUS: Record<string, string> = { REQUESTED: "Requested", RECEIVED: "Received", ACCEPTED: "Accepted", RETURNED: "Returned", NOT_AVAILABLE: "Not available" }
export const PBC_NEXT: Record<string, string[]> = { REQUESTED: ["RECEIVED", "NOT_AVAILABLE"], RECEIVED: ["ACCEPTED", "RETURNED"], RETURNED: ["RECEIVED", "NOT_AVAILABLE"], ACCEPTED: ["RETURNED"], NOT_AVAILABLE: ["REQUESTED"] }
export const PBC_ACTION: Record<string, string> = { RECEIVED: "Mark received", ACCEPTED: "Accept", RETURNED: "Return", NOT_AVAILABLE: "Not available", REQUESTED: "Ask again" }
export const EVIDENCE_SOURCE: Record<string, string> = { CLIENT: "From the client", FIRM: "Obtained by the firm", THIRD_PARTY: "From a third party" }
export const pbcOpen = (engagementStatus: string) => ["ACCEPTED", "PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(engagementStatus)
/** What a move needs before it is offered: the reason for returning or not available; evidence before accepting. */
export function pbcMoveProblem(to: string, note: string, evidenceCount: number): string | null {
  if (to === "ACCEPTED" && evidenceCount === 0) return "Record the evidence received before accepting."
  if ((to === "RETURNED" || to === "NOT_AVAILABLE") && !note.trim()) return "Say why."
  return null
}
export function evidenceProblem(title: string, fileName: string, fileRef: string, description: string, receivedOn: string): string | null {
  if (!title.trim()) return "Name the evidence."
  if (!fileName.trim() && !fileRef.trim() && !description.trim()) return "Give the file name, where it is kept, or a description."
  if (!receivedOn) return "Give the date it was received."
  return null
}

// ---- workpapers ----
export const WP_STATUS: Record<string, string> = { DRAFT: "Draft", PREPARED: "Prepared", REVIEWED: "Reviewed", LOCKED: "Locked" }
export const NOTE_STATUS: Record<string, string> = { OPEN: "Open", ANSWERED: "Answered", CLEARED: "Cleared" }
export const wpOpen = (engagementStatus: string) => ["PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(engagementStatus)
/** What the next move needs, in words, before the button is offered. The server checks the person's team role and that the reviewer is not the preparer. */
export function wpMoveProblem(to: string, body: string, note: string, openNotes: number, uncleared: number): string | null {
  if (to === "PREPARED" && !body.trim()) return "Write the workpaper before signing it off as prepared."
  if (to === "REVIEWED" && openNotes > 0) return "Answer or clear the open review notes first."
  if (to === "LOCKED" && uncleared > 0) return "Clear every review note before locking."
  if (to === "DRAFT" && !note.trim()) return "Say what needs to change."
  return null
}
export const WP_NEXT: Record<string, { to: string; label: string }[]> = {
  DRAFT: [{ to: "PREPARED", label: "Sign off as prepared" }],
  PREPARED: [{ to: "REVIEWED", label: "Sign off as reviewed" }, { to: "DRAFT", label: "Return to preparer" }],
  REVIEWED: [{ to: "LOCKED", label: "Lock" }, { to: "DRAFT", label: "Return to preparer" }],
  LOCKED: [],
}

// ---- confirmations ----
export const CONF_TYPE: Record<string, string> = { BANK: "Bank", DEBTOR: "Debtor", CREDITOR: "Creditor", LEGAL: "Legal", OTHER: "Other" }
export const CONF_STATUS: Record<string, string> = { DRAFT: "Not sent", SENT: "Sent", REPLIED: "Replied", NO_REPLY: "No reply", CANCELLED: "Cancelled" }
/** A reply that differs from the books needs its explanation; the amount is needed when the books have one. */
export function replyProblem(book: number | null, replyAmount: string, repliedOn: string, note: string): string | null {
  if (!repliedOn) return "Give the date the reply was received."
  if (book !== null && replyAmount.trim() === "") return "Enter the amount the other party confirmed."
  if (book !== null && replyAmount.trim() !== "" && Number(replyAmount) !== book && !note.trim()) return "The reply differs from the books; record the explanation."
  return null
}
export const sendProblem = (sentOn: string, dueOn: string): string | null => !sentOn ? "Give the date it was sent." : dueOn && dueOn < sentOn ? "The reply date cannot be before the date sent." : null

// ---- judgmental samples ----
export const SAMPLE_RESULT: Record<string, string> = { PENDING: "Not yet tested", NO_EXCEPTION: "No exception", EXCEPTION: "Exception" }

export function sampleProblem(title: string, population: string, basis: string): string | null {
  if (!title.trim()) return "Give the sample a title."
  if (!population.trim()) return "Describe the population the sample is drawn from."
  if (!basis.trim()) return "Record why these items were selected."
  return null
}

export function sampleResultProblem(result: string, note: string): string | null {
  if (result === "EXCEPTION" && !note.trim()) return "Describe the exception."
  return null
}

export function sampleCompleteProblem(items: number, tested: number, conclusion: string): string | null {
  if (items === 0) return "Add the items selected first."
  if (tested < items) return `Test every item first (${items - tested} not yet tested).`
  if (!conclusion.trim()) return "Record the conclusion."
  return null
}

export const SELECT_METHOD: Record<string, string> = { RANDOM: "Random", SYSTEMATIC: "Systematic (every k-th item)", MONETARY_UNIT: "Monetary unit (larger amounts more likely)", HIGH_VALUE: "High value items plus random of the rest", STRATIFIED: "Stratified by amount bands" }

export function selectProblem(title: string, population: string, size: string, text: string, method = "RANDOM", threshold = "", bands = "", sizes = ""): string | null {
  if (!title.trim()) return "Give the sample a title."
  if (!population.trim()) return "Describe the population the sample is drawn from."
  if (!text.trim()) return "Paste the population to select from."
  const n = Number(size)
  const lines = text.split(/\r?\n/).filter(l => l.trim()).length
  if (method === "STRATIFIED") {
    const b = bands.split(/[,;\s]+/).filter(Boolean).map(Number)
    if (b.length === 0 || b.some(x => !Number.isFinite(x) || x <= 0) || b.some((x, i) => i > 0 && x <= b[i - 1])) return "Enter the band limits, going up, such as 10000, 100000."
    const z = sizes.split(/[,;\s]+/).filter(Boolean).map(Number)
    if (z.length !== b.length + 1 || z.some(x => !Number.isInteger(x) || x < 0)) return `Enter ${b.length + 1} whole numbers to draw, one for each stratum.`
    if (z.reduce((a, c) => a + c, 0) < 1) return "Ask for at least one item."
    return null
  }
  if (method === "HIGH_VALUE") {
    if (threshold.trim() === "" || !(Number(threshold) > 0)) return "Enter the threshold: items at or above it are all selected."
    if (size.trim() === "" || !Number.isInteger(n) || n < 0) return "Enter how many to draw at random from the rest (0 for none)."
    return null
  }
  if (!Number.isInteger(n) || n < 1) return "Enter the sample size."
  if (n > lines) return `The sample size cannot be more than the population (${lines}).`
  return null
}

// ---- trial balance ----
export const TB_KIND: Record<string, string> = { CURRENT: "Current year", PRIOR: "Prior year" }

export function tbImportProblem(label: string, periodEnd: string, text: string): string | null {
  if (!label.trim()) return "Give the trial balance a label."
  if (!periodEnd) return "Enter the period end date."
  if (!text.trim()) return "Paste the trial balance."
  return null
}

/** Balance shown as debit (positive) or credit (negative); a nil balance prints as 0.00. */
export const signedMoney = (n: number | null) => (n === null || n === undefined ? "—" : money(n))

// ---- flux ----
export function thresholdProblem(percent: string, amount: string): string | null {
  for (const [v, l] of [[percent, "percentage"], [amount, "amount"]] as const) {
    if (v.trim() === "") continue
    const n = Number(v)
    if (Number.isNaN(n) || n < 0) return `The ${l} threshold must be a number, zero or more.`
  }
  return null
}

// ---- journal entry testing ----
export interface JournalCriteria { weekend: boolean; round: string; min: string; after: string; before: string; blank: boolean; postedBy: string; account: string; unbalanced: boolean; mode: "ANY" | "ALL" }
export const NO_CRITERIA: JournalCriteria = { weekend: false, round: "", min: "", after: "", before: "", blank: false, postedBy: "", account: "", unbalanced: false, mode: "ANY" }

export function journalCriteriaProblem(c: JournalCriteria): string | null {
  const chosen = c.weekend || c.round.trim() || c.min.trim() || c.after || c.before || c.blank || c.postedBy.trim() || c.account.trim() || c.unbalanced
  if (!chosen) return "Choose at least one criterion."
  if (c.round.trim() && !(Number(c.round) > 0)) return "The round amount must be more than zero."
  if (c.min.trim() && !(Number(c.min) >= 0)) return "The minimum amount must be zero or more."
  if (c.after && c.before && c.after > c.before) return "The start of the date range is after its end."
  return null
}

export function journalCriteriaBody(c: JournalCriteria) {
  return { weekend: c.weekend, roundMultiple: c.round.trim() ? Number(c.round) : null, minAmount: c.min.trim() ? Number(c.min) : null, onOrAfter: c.after || null, onOrBefore: c.before || null,
    blankDescription: c.blank, postedBy: c.postedBy.trim() || null, accountCode: c.account.trim() || null, unbalanced: c.unbalanced, mode: c.mode }
}

// ---- misstatements ----
export const MIS_KIND: Record<string, string> = { FACTUAL: "Factual", JUDGMENTAL: "Judgmental", PROJECTED: "Projected" }
export const MIS_STATUS: Record<string, string> = { IDENTIFIED: "Not yet resolved", ADJUSTED: "Corrected by management", UNADJUSTED: "Left uncorrected" }

export function misstatementProblem(description: string, profit: string, netAssets: string): string | null {
  if (!description.trim()) return "Describe the misstatement."
  if (!profit.trim() && !netAssets.trim()) return "Enter the effect on profit, on net assets, or both."
  for (const v of [profit, netAssets]) if (v.trim() && Number.isNaN(Number(v))) return "An effect must be a number."
  return null
}

export function misResolveProblem(response: string): string | null {
  return response.trim() ? null : "Record management's response."
}

// ---- representation letters ----
export const REP_STATUS: Record<string, string> = { DRAFT: "Draft", REQUESTED: "Sent to management", RECEIVED: "Signed by management", DECLINED: "Declined by management", SUPERSEDED: "Replaced by a later version" }

export function repReceivedProblem(signedOn: string, name: string, sentOn: string | null): string | null {
  if (!name.trim()) return "Say who signed for management."
  if (!signedOn) return "Give the date it was signed."
  if (sentOn && signedOn < sentOn) return "It cannot be signed before it was sent."
  return null
}

// ---- going concern and subsequent events checklists ----
export const CHECK_LISTS: Record<string, string> = { GOING_CONCERN: "Going concern", SUBSEQUENT_EVENTS: "Subsequent events" }
export const CHECK_STATUS: Record<string, string> = { OPEN: "Open", DONE: "Done", NOT_NEEDED: "Not needed" }

// ---- engagement quality review ----
export const EQR_STATUS: Record<string, string> = { OPEN: "Waiting for the team", ANSWERED: "Answered, waiting for the reviewer", CLEARED: "Cleared" }

// ---- report ----
export const REPORT_STATUS: Record<string, string> = { DRAFT: "Draft", APPROVED: "Approved by a partner", ISSUED: "Issued", SUPERSEDED: "Replaced by a later version" }

// ---- firm quality management ----
export const QM_AREAS: Record<string, string> = {
  GOVERNANCE_AND_LEADERSHIP: "Governance and leadership", ETHICAL_REQUIREMENTS: "Ethical requirements", ACCEPTANCE_AND_CONTINUANCE: "Acceptance and continuance",
  ENGAGEMENT_PERFORMANCE: "Engagement performance", RESOURCES: "Resources", INFORMATION_AND_COMMUNICATION: "Information and communication",
  MONITORING_AND_REMEDIATION: "Monitoring and remediation", OTHER: "Other" }
export const QM_DEF_STATUS: Record<string, string> = { OPEN: "Open", REMEDIATING: "Being remedied", CLOSED: "Closed" }

export function qmCheckProblem(result: string, note: string, on: string): string | null {
  if (!on) return "Give the date of the check."
  if (result === "ISSUES_NOTED" && !note.trim()) return "Describe the issues noted."
  return null
}

// ---- inspection summary ----
export interface InspectionRowLike { reference: string; name: string; status: string; workpapers: number; workpapersLocked: number; reviewNotesNotCleared: number; misstatementsUnresolved: number; misstatementsUncorrected: number
  checklistItemsOpen: number; qualityReviewSignedOff: boolean; representationStatus: string | null; reportIssued: string | null; fileAssembled: string | null; retainUntil: string | null
  assemblyStatus?: string | null; assemblyDue?: string | null; changesAfterAssembly?: number }

const csvCell = (v: string | number | boolean | null) => { const s = v === null ? "" : String(v); return /[",\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s }

/** One line per engagement, for opening in a spreadsheet. Counts only; nothing is scored. */
export function inspectionCsv(rows: InspectionRowLike[]): string {
  const head = ["Reference", "Engagement", "Status", "Workpapers", "Workpapers locked", "Review notes not cleared", "Misstatements not resolved", "Misstatements left uncorrected",
    "Checklist items open", "Quality review signed off", "Representation letter", "Report issued", "File assembled", "Keep until", "Assembly due", "Assembly status", "Changes after assembly"]
  const lines = rows.map(r => [r.reference, r.name, r.status, r.workpapers, r.workpapersLocked, r.reviewNotesNotCleared, r.misstatementsUnresolved, r.misstatementsUncorrected,
    r.checklistItemsOpen, r.qualityReviewSignedOff ? "yes" : "no", r.representationStatus, r.reportIssued, r.fileAssembled, r.retainUntil, r.assemblyDue ?? null, r.assemblyStatus ?? null, r.changesAfterAssembly ?? 0].map(csvCell).join(","))
  return [head.join(","), ...lines].join("\n")
}

export interface TimeReportEngagement { reference: string; name: string; clientName: string; status: string; budgetHours: number | null; budgetFee: number | null
  hoursInPeriod: number; billableInPeriod: number; hoursToDate: number; usedPercent: number | null; overBudget: boolean; lastEntry: string | null }
export interface TimeReportPerson { name: string; hoursInPeriod: number; billableInPeriod: number; engagements: number }

/** The period check the server also makes: both dates or neither, in order. */
export function reportPeriodProblem(from: string, to: string): string | null {
  if (!from && !to) return null
  if (!from || !to) return "Give both the start and the end of the period, or neither"
  return from > to ? "The start of the period must not be after its end" : null
}

/** Hours against budget, one line per engagement, for opening in a spreadsheet. Hours only: no rates are held, so no value of time is shown. */
export function timeReportCsv(rows: TimeReportEngagement[]): string {
  const head = ["Reference", "Engagement", "Client", "Status", "Budget hours", "Fee budget", "Hours in period", "Billable in period", "Hours to date", "Used of budget (%)", "Over budget", "Last entry"]
  const lines = rows.map(r => [r.reference, r.name, r.clientName, r.status, r.budgetHours, r.budgetFee, r.hoursInPeriod, r.billableInPeriod, r.hoursToDate, r.usedPercent, r.overBudget ? "yes" : "no", r.lastEntry]
    .map(v => csvCell(v as string | number | null)).join(","))
  return [head.join(","), ...lines].join("\n")
}

export const ASSEMBLY_STATUS: Record<string, string> = { NO_REPORT: "No report yet", DUE: "Due", OVERDUE: "Overdue", ON_TIME: "Assembled in time", LATE: "Assembled late" }

/** One line saying where the file stands against the assembly period; empty when there is no report yet. */
export function assemblyDeadlineText(d: { status: string; dueDate: string | null; daysLeft: number | null } | null | undefined): string {
  if (!d || d.status === "NO_REPORT" || !d.dueDate) return ""
  if (d.status === "DUE") return d.daysLeft === 0 ? `Due today (${d.dueDate})` : `Due ${d.dueDate} · ${d.daysLeft} day${d.daysLeft === 1 ? "" : "s"} left`
  if (d.status === "OVERDUE") { const n = Math.abs(d.daysLeft ?? 0); return `Overdue: was due ${d.dueDate} · ${n} day${n === 1 ? "" : "s"} ago` }
  return d.status === "LATE" ? `Assembled after the due date (${d.dueDate})` : `Assembled by the due date (${d.dueDate})`
}

// ---- group components ----
export const COMPONENT_SCOPE: Record<string, string> = { FULL_SCOPE: "Full scope", SPECIFIED_PROCEDURES: "Specified procedures", REVIEW: "Review", GROUP_LEVEL_ONLY: "Group level only", OTHER: "Other" }

export function componentProblem(name: string, kind: string, linked: string, auditor: string, materiality: string): string | null {
  if (!name.trim()) return "Give the component a name."
  if (kind === "INTERNAL" && !linked) return "Choose the firm's engagement for this component."
  if (kind === "EXTERNAL" && !auditor.trim()) return "Name the component auditor."
  if (materiality.trim() && (Number.isNaN(Number(materiality)) || Number(materiality) < 0)) return "Component materiality must be a number, zero or more."
  return null
}

// ---- transparency report ----
export const TRANSPARENCY_STATUS: Record<string, string> = { DRAFT: "Draft", APPROVED: "Approved", PUBLISHED: "Published", SUPERSEDED: "Replaced by a later version" }

// ---- tick marks and tie-outs ----
export const TIE_STATE: Record<string, string> = { AGREES: "Agrees", EXPLAINED: "Difference explained", UNEXPLAINED: "Difference not explained" }

export function tieOutProblem(description: string, labelA: string, amountA: string, labelB: string, amountB: string): string | null {
  if (!description.trim()) return "Say what is being tied out."
  if (!labelA.trim() || !labelB.trim()) return "Name both sources."
  if (amountA.trim() === "" || Number.isNaN(Number(amountA)) || amountB.trim() === "" || Number.isNaN(Number(amountB))) return "Enter both amounts as numbers."
  return null
}

export function tickProblem(symbol: string, meaning: string): string | null {
  if (!symbol.trim()) return "Give the tick mark a symbol."
  if (symbol.trim().length > 4 || /\s/.test(symbol.trim())) return "A symbol is up to 4 characters with no spaces."
  if (!meaning.trim()) return "Say what the tick mark means."
  return null
}

// ---- draft financial statements ----
export const FS_CLASS: Record<string, string> = { ASSET: "Asset", LIABILITY: "Liability", EQUITY: "Equity", INCOME: "Income", EXPENSE: "Expense" }

export function fsLineProblem(caption: string, section: string, order: string, tag = ""): string | null {
  if (!caption.trim()) return "Give the statement line (the caption used in the account map)."
  if (!section.trim()) return "Give the heading it sits under, for example Current assets."
  if (order.trim() !== "" && (!Number.isInteger(Number(order)) || Number(order) < 0 || Number(order) > 9999)) return "The order is a whole number from 0 to 9999."
  if (tag.trim() !== "" && !/^[A-Za-z][A-Za-z0-9_.-]*:[A-Za-z_][A-Za-z0-9_.-]*$/.test(tag.trim())) return "A taxonomy element looks like prefix:ElementName, as it appears in the taxonomy."
  return null
}

/** The draft as CSV: heading rows, then one row per line with current and prior amounts. */
export function statementsCsv(d: { position: { label: string; items: { caption: string; current: number | null; prior: number | null }[]; total: { current: number | null; prior: number | null } }[]; profit: { label: string; items: { caption: string; current: number | null; prior: number | null }[]; total: { current: number | null; prior: number | null } }[] }): string {
  const cell = (v: string | number | null) => { const s = v === null || v === undefined ? "" : String(v); return /[",\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s }
  const out = [["Statement", "Heading", "Line", "Current year", "Prior year"].map(cell).join(",")]
  const add = (name: string, secs: typeof d.position) => secs.forEach(s => {
    s.items.forEach(i => out.push([name, s.label, i.caption, i.current, i.prior].map(cell).join(",")))
    out.push([name, s.label, "Total " + s.label.toLowerCase(), s.total.current, s.total.prior].map(cell).join(","))
  })
  add("Financial position", d.position)
  add("Profit or loss", d.profit)
  return out.join("\n")
}

export interface AccessLogEntry { id: number; userName: string | null; engagementReference: string | null; entityType: string; action: string; source: string; at: string }

const ACCESS_WHAT: Record<string, string> = { WORKPAPER: "workpaper", INSPECTION_REPORT: "engagement summary", TIME_REPORT: "time and budget report", ENGAGEMENT_FILE: "engagement file (zip)", EVIDENCE_FILE: "evidence file" }

/** One line for an access log entry, for example "Opened a workpaper" or "Downloaded the time and budget report (reported by the browser)". */
export function accessLogText(e: Pick<AccessLogEntry, "entityType" | "action" | "source">): string {
  const what = ACCESS_WHAT[e.entityType] ?? e.entityType.toLowerCase()
  if (e.action === "VIEW") return `Opened a ${what}`
  return `Downloaded the ${what}${e.source === "CLIENT" ? " (reported by the browser)" : ""}`
}

export interface EvidenceFileInfo { id: string; evidenceId: string; version: number; fileName: string; sizeBytes: number; sha256: string; uploadedByName: string | null; uploadedAt: string }

export function fileSizeText(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

/** First 12 characters of the hash, enough to compare by eye; the full value is in the title of the element showing it. */
export const shortHash = (sha: string): string => sha.slice(0, 12)

/** Why a file cannot be attached, before it is sent; null when it looks fine. The server checks the contents. */
export function attachProblem(name: string, size: number): string | null {
  if (!/\.(pdf|png|jpe?g|docx?|xlsx?)$/i.test(name)) return "Attach a PDF, image, Word or Excel file."
  if (size <= 0) return "That file is empty."
  if (size > 10 * 1024 * 1024) return "The file is larger than 10 MB."
  return null
}

/** " · by Thandi Nkosi" for a history line; "unknown user" when the name is missing, so a gap is visible rather than silent. */
export const byText = (name?: string | null): string => ` · by ${name && name.trim() ? name.trim() : "unknown user"}`

// ---- ratios from the draft statements ----
export interface RatioPair { current: number | null; prior: number | null }
export interface RatioTotals { assets: RatioPair; liabilities: RatioPair; equity: RatioPair; result: RatioPair; income: RatioPair; expenses: RatioPair }
export interface RatioRow { key: string; label: string; how: string; kind: "times" | "percent"; current: number | null; prior: number | null }

const div = (a: number | null | undefined, b: number | null | undefined): number | null => (a == null || b == null || b === 0 ? null : a / b)
const change = (cur: number | null | undefined, pri: number | null | undefined): number | null => (cur == null || pri == null || pri === 0 ? null : (cur - pri) / Math.abs(pri))
const eq = (t: RatioTotals, k: "current" | "prior"): number | null => (t.equity[k] == null || t.result[k] == null ? null : (t.equity[k] as number) + (t.result[k] as number))

/**
 * Ratios worked out from the class totals of the draft statements only (assets, liabilities, equity, income, expenses). They need no judgement about
 * which lines are current, so there is no current ratio. A ratio is empty when it cannot be worked out (nothing to divide by, or no prior year).
 * They are prompts to ask questions, not conclusions.
 */
export function statementRatios(t: RatioTotals): RatioRow[] {
  const both = (f: (k: "current" | "prior") => number | null) => ({ current: f("current"), prior: f("prior") })
  const rows: Omit<RatioRow, "current" | "prior">[] = [
    { key: "margin", label: "Profit margin", how: "profit or loss ÷ income", kind: "percent" },
    { key: "expenses", label: "Expenses as a share of income", how: "expenses ÷ income", kind: "percent" },
    { key: "roa", label: "Return on assets", how: "profit or loss ÷ total assets", kind: "percent" },
    { key: "equityRatio", label: "Equity share of assets", how: "(equity + profit or loss) ÷ total assets", kind: "percent" },
    { key: "gearing", label: "Liabilities to equity", how: "liabilities ÷ (equity + profit or loss)", kind: "times" },
  ]
  const calc: Record<string, { current: number | null; prior: number | null }> = {
    margin: both(k => div(t.result[k], t.income[k])),
    expenses: both(k => div(t.expenses[k], t.income[k])),
    roa: both(k => div(t.result[k], t.assets[k])),
    equityRatio: both(k => div(eq(t, k), t.assets[k])),
    gearing: both(k => div(t.liabilities[k], eq(t, k))),
  }
  const out: RatioRow[] = rows.map(r => ({ ...r, ...calc[r.key] }))
  out.push({ key: "incomeChange", label: "Change in income on prior year", how: "(this year − last year) ÷ last year", kind: "percent", current: change(t.income.current, t.income.prior), prior: null })
  out.push({ key: "expenseChange", label: "Change in expenses on prior year", how: "(this year − last year) ÷ last year", kind: "percent", current: change(t.expenses.current, t.expenses.prior), prior: null })
  out.push({ key: "resultChange", label: "Change in profit or loss on prior year", how: "(this year − last year) ÷ size of last year", kind: "percent", current: change(t.result.current, t.result.prior), prior: null })
  return out
}

export function ratioText(v: number | null, kind: "times" | "percent"): string {
  if (v == null || !Number.isFinite(v)) return "–"
  return kind === "percent" ? `${(v * 100).toFixed(1)}%` : `${v.toFixed(2)} times`
}
