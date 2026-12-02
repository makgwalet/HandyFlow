// Pure helpers for the staff Desk screens (priority matrix, labels, portal link).

export type Level = 'LOW' | 'MEDIUM' | 'HIGH'
export interface MatrixCell { impact: string; urgency: string; priority: string }

export const LEVELS: Level[] = ['HIGH', 'MEDIUM', 'LOW']
export const PRIORITIES = ['URGENT', 'HIGH', 'NORMAL', 'LOW']

export const PROFILE_LABELS: Record<string, string> = {
  BUSINESS_HELPDESK: 'Business helpdesk',
  IT_ESM: 'IT and enterprise service management',
}

export const TYPE_LABELS: Record<string, string> = {
  INCIDENT: 'Incident', SERVICE_REQUEST: 'Service request', ENQUIRY: 'Enquiry', COMPLAINT: 'Complaint',
  INTERNAL: 'Internal', MAINTENANCE: 'Maintenance', VENDOR_QUERY: 'Vendor query', ACCESS: 'Access',
}

export const typeLabel = (t: string | null | undefined) => (t ? TYPE_LABELS[t] ?? t : '—')
export const levelLabel = (l: string | null | undefined) => (l ? l.charAt(0) + l.slice(1).toLowerCase() : '—')

/** The grid priority for impact x urgency, or null while either is not chosen. */
export function matrixPriority(grid: MatrixCell[] | undefined, impact: string, urgency: string): string | null {
  if (!impact || !urgency || !grid) return null
  return grid.find(c => c.impact === impact && c.urgency === urgency)?.priority ?? null
}

/** Whether a chosen priority differs from the calculated one, so a reason is needed (mirrors the server). */
export function needsOverrideReason(calculated: string | null, chosen: string): boolean {
  return calculated !== null && chosen !== calculated
}

/** Message for the create form, or null when it can be sent. */
export function validateClassification(impact: string, urgency: string, calculated: string | null, chosen: string, reason: string): string | null {
  if (!!impact !== !!urgency) return 'Choose both impact and urgency, or neither.'
  if (needsOverrideReason(calculated, chosen) && !reason.trim()) {
    return `The grid gives ${calculated}. Write a reason to use ${chosen} instead.`
  }
  return null
}

/** The public address customers use to log a request, or null when the company has no slug. */
export function portalSubmitUrl(origin: string, slug: string | null | undefined): string | null {
  const s = (slug ?? '').trim()
  return s ? `${origin.replace(/\/+$/, '')}/support/new/${encodeURIComponent(s)}` : null
}

// ── Business calendar ──────────────────────────────────────────────────────

export const DAY_CODES = ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN']
export const DAY_LABELS: Record<string, string> = { MON: 'Mon', TUE: 'Tue', WED: 'Wed', THU: 'Thu', FRI: 'Fri', SAT: 'Sat', SUN: 'Sun' }

export interface Holiday { date: string; name: string }
export interface BusinessCalendar {
  timeZone: string; workStart: string; workEnd: string; workDays: string[]
  useBusinessHours: boolean; holidays: Holiday[]
}

/** Message for the calendar form, or null when it can be saved (mirrors the server). */
export function validateCalendar(c: BusinessCalendar): string | null {
  if (!c.timeZone.trim()) return 'Enter a time zone, for example Africa/Johannesburg.'
  if (!/^\d{2}:\d{2}$/.test(c.workStart) || !/^\d{2}:\d{2}$/.test(c.workEnd)) return 'Enter working hours as 08:00 and 17:00.'
  if (c.workEnd <= c.workStart) return 'Work must end after it starts.'
  if (c.workDays.length === 0) return 'Choose at least one working day.'
  if (c.holidays.length > 200) return 'There can be at most 200 holidays.'
  const seen = new Set<string>()
  for (const h of c.holidays) {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(h.date)) return 'Every holiday needs a date.'
    if (!h.name.trim()) return 'Every holiday needs a name.'
    if (h.name.trim().length > 120) return 'Holiday names can be at most 120 characters.'
    if (seen.has(h.date)) return `${h.date} is listed twice.`
    seen.add(h.date)
  }
  return null
}

/** Toggles a day in the working-day list, keeping Monday-to-Sunday order. */
export function toggleDay(days: string[], day: string): string[] {
  const next = days.includes(day) ? days.filter(d => d !== day) : [...days, day]
  return DAY_CODES.filter(d => next.includes(d))
}

/** Time left on a ticket's SLA clock in plain words ("2h left", "3h overdue"). */
export function dueLabel(dueAt: string | null | undefined, nowMs: number = Date.now()): string {
  if (!dueAt) return '—'
  const hrs = Math.round((new Date(dueAt).getTime() - nowMs) / 3_600_000)
  if (hrs < 0) return `${Math.abs(hrs)}h overdue`
  if (hrs < 24) return `${hrs}h left`
  return `${Math.round(hrs / 24)}d left`
}

// ── SLA warning rules and history ──────────────────────────────────────────

export interface EscalationRule { clock: string; percent: number; notifyTarget: string }
export interface SlaEvent { clock: string; kind: string; percent: number; at: string }

export const CLOCK_LABELS: Record<string, string> = { FIRST_RESPONSE: 'First response', RESOLUTION: 'Resolution' }
export const TARGET_LABELS: Record<string, string> = { ASSIGNEE: 'The assigned agent (or the company contact if unassigned)', ADMIN: 'The company contact' }

/** Message for the rules form, or null when it can be saved (mirrors the server). */
export function validateRules(rules: EscalationRule[]): string | null {
  if (rules.length > 10) return 'A company can have at most 10 warning rules.'
  const seen = new Set<string>()
  for (const r of rules) {
    if (!Number.isInteger(r.percent) || r.percent < 1 || r.percent > 99) return 'Each percentage must be a whole number from 1 to 99.'
    const key = `${r.clock}|${r.percent}`
    if (seen.has(key)) return `${CLOCK_LABELS[r.clock] ?? r.clock} already has a warning at ${r.percent}%.`
    seen.add(key)
  }
  return null
}

export function eventLabel(e: SlaEvent): string {
  const clock = (CLOCK_LABELS[e.clock] ?? e.clock).toLowerCase()
  return e.kind === 'BREACH' ? `Missed the ${clock} deadline` : `Warning: ${e.percent}% of ${clock} time used`
}

/** "93.5%" or a dash when there were no resolved tickets to measure. */
export function complianceLabel(p: number | null | undefined): string {
  return p === null || p === undefined ? '—' : `${p}%`
}

// ── Service catalogue ──────────────────────────────────────────────────────

export interface CatalogueField { key: string; label: string; type: string; required: boolean; options?: string[] | null }
export interface CatalogueItem {
  id: string; name: string; description: string | null; categoryId: string | null; ticketType: string
  impact: string; urgency: string; form: CatalogueField[]; requiresApproval: boolean
  approverId: string | null; approverName: string | null; portalVisible: boolean; active: boolean; sortOrder: number
}
export interface PortalCatalogueItem { id: string; name: string; description: string | null; needsApproval: boolean; form: CatalogueField[] }

export const FIELD_TYPE_LABELS: Record<string, string> = {
  TEXT: 'Short text', TEXTAREA: 'Long text', NUMBER: 'Number', DATE: 'Date', SELECT: 'Choice list', YES_NO: 'Yes / No',
}
export const APPROVAL_LABELS: Record<string, string> = {
  NOT_REQUIRED: 'No approval needed', PENDING: 'Waiting for approval', APPROVED: 'Approved', REJECTED: 'Declined',
}
export const approvalLabel = (s: string | null | undefined) => APPROVAL_LABELS[s ?? ''] ?? '—'

/** A question key from its label: lower-case, underscores, unique among the existing keys. */
export function keyFromLabel(label: string, existing: string[]): string {
  let base = label.toLowerCase().replace(/[^a-z0-9]+/g, '_').replace(/^_+|_+$/g, '').slice(0, 36)
  if (!/^[a-z]/.test(base)) base = `q_${base}`.replace(/_+$/, '')
  if (base === 'q') base = 'question'
  let key = base, n = 2
  while (existing.includes(key)) key = `${base}_${n++}`
  return key
}

/** Message for the item form, or null when it can be saved (mirrors the server). */
export function validateItemDraft(d: { name: string; requiresApproval: boolean; approverId: string | null; form: CatalogueField[] }): string | null {
  if (!d.name.trim()) return 'Give the item a name.'
  if (d.name.trim().length > 150) return 'The name is too long (maximum 150 characters).'
  if (d.requiresApproval && !d.approverId) return 'Choose who approves requests for this item.'
  if (d.form.length > 20) return 'A form can have at most 20 questions.'
  const keys = new Set<string>()
  for (const f of d.form) {
    if (!f.label.trim()) return 'Every question needs a label.'
    if (keys.has(f.key)) return `Two questions share the key '${f.key}'.`
    keys.add(f.key)
    if (f.type === 'SELECT') {
      const o = (f.options ?? []).map(s => s.trim())
      if (o.length < 2 || o.some(s => !s)) return `'${f.label.trim()}' needs at least two choices.`
      if (new Set(o).size !== o.length) return `'${f.label.trim()}' lists a choice twice.`
    }
  }
  return null
}

/** Message for the answers given to a catalogue form, or null when they can be sent (mirrors the server). */
export function validateAnswers(form: CatalogueField[], answers: Record<string, string>): string | null {
  for (const f of form) {
    const v = (answers[f.key] ?? '').trim()
    if (!v) { if (f.required) return `${f.label} is required.`; continue }
    if (f.type === 'TEXT' && v.length > 200) return `${f.label} is too long (maximum 200 characters).`
    if (f.type === 'TEXTAREA' && v.length > 2000) return `${f.label} is too long (maximum 2000 characters).`
    if (f.type === 'NUMBER' && (v.length > 20 || !/^[+-]?(\d+\.?\d*|\.\d+)$/.test(v))) return `${f.label} must be a number.`
    if (f.type === 'DATE' && !/^\d{4}-\d{2}-\d{2}$/.test(v)) return `${f.label} must be a date.`
    if (f.type === 'SELECT' && !(f.options ?? []).some(o => o.trim() === v)) return `${f.label} is not one of the choices.`
    if (f.type === 'YES_NO' && v !== 'YES' && v !== 'NO') return `${f.label} must be Yes or No.`
  }
  return null
}

/** Only answers with a value, trimmed, ready to send. */
export function cleanAnswers(form: CatalogueField[], answers: Record<string, string>): Record<string, string> {
  const out: Record<string, string> = {}
  for (const f of form) { const v = (answers[f.key] ?? '').trim(); if (v) out[f.key] = v }
  return out
}

export function portalCatalogueUrl(origin: string, slug: string | null | undefined): string | null {
  const s = (slug ?? '').trim()
  return s ? `${origin.replace(/\/+$/, '')}/support/catalogue/${encodeURIComponent(s)}` : null
}

/** A decision can only be sent when a decline has a reason. */
export function decisionError(approve: boolean, comment: string): string | null {
  if (!approve && !comment.trim()) return 'Give a reason when declining a request.'
  if (comment.trim().length > 500) return 'The comment is too long (maximum 500 characters).'
  return null
}

// ── Attachments ────────────────────────────────────────────────────────────

export const ATTACH_EXTENSIONS = ['pdf', 'png', 'jpg', 'jpeg', 'doc', 'docx', 'xls', 'xlsx']
export const ATTACH_ACCEPT = ATTACH_EXTENSIONS.map(e => `.${e}`).join(',')
export const MAX_STAFF_MB = 10
export const MAX_CUSTOMER_MB = 5

export interface TicketFile {
  id: string; fileName: string; contentType: string; size: number; uploadedBy: string | null
  uploadedByType: string; shared: boolean; scanStatus: string; createdAt: string
}
export interface PortalFile { id: string; fileName: string; size: number; mine: boolean; createdAt: string }

/** "850 KB", "2.4 MB". */
export function formatSize(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes < 0) return '—'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

/** Message when a chosen file cannot be attached, or null (mirrors the server's first checks; the server still checks the contents). */
export function validateFile(file: { name: string; size: number }, customer: boolean): string | null {
  if (!file.size) return 'The file is empty.'
  const maxMb = customer ? MAX_CUSTOMER_MB : MAX_STAFF_MB
  if (file.size > maxMb * 1024 * 1024) return `The file is too large (maximum ${maxMb} MB).`
  const dot = file.name.lastIndexOf('.')
  const ext = dot >= 0 ? file.name.slice(dot + 1).toLowerCase() : ''
  if (!ATTACH_EXTENSIONS.includes(ext)) return `Attach a PDF, image, Word or Excel file (${ATTACH_EXTENSIONS.map(e => '.' + e).join(', ')}).`
  return null
}

export const scanLabel = (s: string) => (s === 'CLEAN' ? 'Scanned' : 'Not scanned')

// ── Knowledge base ─────────────────────────────────────────────────────────

export interface KbListItem { id: string; title: string; snippet: string; status: string; audience: string; helpfulYes: number; helpfulNo: number; updatedAt: string }
export interface KbArticle {
  id: string; title: string; summary: string | null; body: string; categoryId: string | null; status: string; audience: string
  authorName: string | null; helpfulYes: number; helpfulNo: number; viewCount: number; publishedAt: string | null; updatedAt: string
}
export interface PortalKbItem { id: string; title: string; snippet: string }
export interface PortalKbArticle { id: string; title: string; summary: string | null; body: string; updatedAt: string }

export const KB_STATUS_LABELS: Record<string, string> = { DRAFT: 'Draft', PUBLISHED: 'Published', ARCHIVED: 'Archived' }
export const KB_AUDIENCE_LABELS: Record<string, string> = { INTERNAL: 'Staff only', PUBLIC: 'Customers can read' }

/** Where an article may go next (mirrors the server). */
export function kbNextStatuses(status: string): string[] {
  return status === 'DRAFT' ? ['PUBLISHED'] : status === 'PUBLISHED' ? ['ARCHIVED', 'DRAFT'] : status === 'ARCHIVED' ? ['DRAFT'] : []
}
export const KB_MOVE_LABELS: Record<string, string> = { PUBLISHED: 'Publish', ARCHIVED: 'Archive', DRAFT: 'Return to draft' }

/** Message for the article form, or null when it can be saved (mirrors the server). */
export function validateArticle(a: { title: string; summary: string; body: string }): string | null {
  if (!a.title.trim()) return 'Give the article a title.'
  if (a.title.trim().length > 200) return 'The title is too long (maximum 200 characters).'
  if (a.summary.trim().length > 500) return 'The summary is too long (maximum 500 characters).'
  if (!a.body.trim()) return 'Write the article text.'
  if (a.body.length > 20000) return 'The article is too long (maximum 20000 characters).'
  return null
}

/** Whether a typed subject has enough substance to look for help articles (two words of 4 or more letters). */
export function suggestQuery(subject: string): string | null {
  const words = subject.toLowerCase().split(/[^\p{L}\p{N}]+/u).filter(w => w.length >= 4)
  return words.length >= 2 ? words.slice(0, 8).join(' ') : null
}

export function kbArticleUrl(origin: string, slug: string | null | undefined, id: string): string | null {
  const s = (slug ?? '').trim()
  return s ? `${origin.replace(/\/+$/, '')}/support/kb/${encodeURIComponent(s)}/${id}` : null
}

/** "83% found this helpful (12 votes)" or null when nobody has voted. */
export function helpfulLabel(yes: number, no: number): string | null {
  const total = yes + no
  return total === 0 ? null : `${Math.round((yes / total) * 100)}% found this helpful (${total} vote${total === 1 ? '' : 's'})`
}

export const REOPEN_SLA_LABELS: Record<string, string> = {
  RESTART: 'Start the resolution clock again',
  CONTINUE: 'Keep the original deadline',
}

/** The prefix upper-cased, or null when it is not 2 to 6 letters. */
export function cleanPrefix(raw: string): string | null {
  const p = raw.trim().toUpperCase()
  return /^[A-Z]{2,6}$/.test(p) ? p : null
}

/** What a ticket number will look like, for the settings preview. */
export function exampleTicketNumber(prefix: string, year: number, seq = 123): string | null {
  const p = cleanPrefix(prefix)
  return p ? `${p}-${year}-${String(seq).padStart(6, '0')}` : null
}

export function validateTicketSettings(prefix: string, windowDays: number): string | null {
  if (!cleanPrefix(prefix)) return 'The ticket prefix must be 2 to 6 letters (for example HD or SUP).'
  if (!Number.isInteger(windowDays) || windowDays < 0 || windowDays > 90) return 'The reopening window must be a whole number from 0 to 90 days.'
  return null
}

/** "Reopened 2 times" or null when never reopened. */
export function reopenedLabel(count: number | null | undefined): string | null {
  if (!count || count < 1) return null
  return count === 1 ? 'Reopened once' : `Reopened ${count} times`
}

export const RESTRICTION_LABELS: Record<string, string> = { HR: 'HR', PAYROLL: 'Payroll', LEGAL: 'Legal', OTHER: 'Other confidential' }
export const MAX_ACCESS_LIST = 25

/** Adds the id when absent, removes it when present. */
export function toggleId(list: string[], id: string): string[] {
  return list.includes(id) ? list.filter(x => x !== id) : [...list, id]
}

export function validateRestriction(restricted: boolean, category: string, accessCount: number): string | null {
  if (!restricted) return null
  if (!RESTRICTION_LABELS[category]) return 'Choose a category: HR, payroll, legal or other.'
  if (accessCount > MAX_ACCESS_LIST) return `A confidential ticket can name at most ${MAX_ACCESS_LIST} people.`
  return null
}

export function restrictionLabel(category: string | null | undefined): string {
  return category ? `Confidential (${RESTRICTION_LABELS[category] ?? category})` : 'Confidential'
}

export function validateTeam(name: string): string | null {
  const n = name.trim()
  if (!n) return 'A team needs a name.'
  if (n.length > 100) return 'Team names can be at most 100 characters.'
  return null
}

export interface UsageMeter { key: string; label: string; unit: string; used: number; limit: number | null; percent: number | null; level: string; metered: boolean }

const LEVEL_RANK: Record<string, number> = { NONE: 0, NO_LIMIT: 0, NEAR_LIMIT: 1, CLOSE_TO_LIMIT: 2, AT_LIMIT: 3 }

/** "170 of 200 tickets (85%)", or "12 agents (no limit)" when there is no limit. */
export function meterText(m: UsageMeter): string {
  if (!m.metered) return 'Not counted yet'
  if (m.limit == null) return `${m.used.toLocaleString('en-ZA')} ${m.unit} (no limit)`
  return `${m.used.toLocaleString('en-ZA')} of ${m.limit.toLocaleString('en-ZA')} ${m.unit} (${m.percent ?? 0}%)`
}

/** The meters at 80% or more, fullest first. */
export function metersNeedingAttention(meters: UsageMeter[]): UsageMeter[] {
  return meters.filter(m => m.metered && (LEVEL_RANK[m.level] ?? 0) >= 1)
    .sort((a, b) => (LEVEL_RANK[b.level] ?? 0) - (LEVEL_RANK[a.level] ?? 0) || (b.percent ?? 0) - (a.percent ?? 0))
}

/** One sentence for the banner, or null when nothing is near a limit. */
export function usageBanner(meters: UsageMeter[]): string | null {
  const worst = metersNeedingAttention(meters)[0]
  if (!worst) return null
  return worst.level === 'AT_LIMIT'
    ? `Your plan's limit has been reached: ${meterText(worst)} for ${worst.label.toLowerCase()}.`
    : `You are close to your plan's limit: ${meterText(worst)} for ${worst.label.toLowerCase()}.`
}

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

/** The ticket id from a staff link such as /desk/tickets/<id>, or null when it is not a ticket id. */
export function ticketIdFromParam(param: string | undefined | null): string | null {
  const v = (param ?? '').trim()
  return UUID_RE.test(v) ? v.toLowerCase() : null
}

export const CATEGORY_MAX_NAME = 100
const HEX_COLOUR = /^#[0-9a-fA-F]{6}$/

/** Mirrors the server's category rules so the screen can say what is wrong before saving. */
export function validateCategory(name: string, color: string, sortOrder: number): string | null {
  if (!name.trim()) return 'A category needs a name.'
  if (name.trim().length > CATEGORY_MAX_NAME) return `A category name can be at most ${CATEGORY_MAX_NAME} characters.`
  if (color.trim() && !HEX_COLOUR.test(color.trim())) return 'The colour must look like #1A2B3C.'
  if (!Number.isInteger(sortOrder) || sortOrder < 0 || sortOrder > 9999) return 'The order must be a whole number from 0 to 9999.'
  return null
}

export function categoryUsage(count: number): string {
  return count === 0 ? 'Not used yet' : count === 1 ? 'Used on 1 ticket' : `Used on ${count} tickets`
}

/** "4.3 (12)" for an average rating and its number of ratings, or a dash when nobody has rated. */
export function csatLabel(average: number | null | undefined, responses: number | null | undefined): string {
  if (average === null || average === undefined || !responses) return '—'
  return `${average.toFixed(1)} (${responses})`
}

// ── Problem, change and major-incident records ───────────────────────────────

export type RecordKind = 'PROBLEM' | 'CHANGE' | 'MAJOR_INCIDENT'

export const RECORD_KINDS: { kind: RecordKind; tab: string; one: string }[] = [
  { kind: 'PROBLEM', tab: 'Problems', one: 'problem' },
  { kind: 'CHANGE', tab: 'Changes', one: 'change' },
  { kind: 'MAJOR_INCIDENT', tab: 'Major incidents', one: 'major incident' },
]

export function recordKindLabel(kind: string): string {
  return RECORD_KINDS.find(k => k.kind === kind)?.one ?? kind.toLowerCase()
}

/** "KNOWN_ERROR" becomes "Known error". */
export function recordStatusLabel(status: string): string {
  const s = status.replace(/_/g, ' ').toLowerCase()
  return s.charAt(0).toUpperCase() + s.slice(1)
}

/** A status line from the server ("NEW to KNOWN_ERROR: note") in plain words ("New to known error: note"). Anything else is left alone. */
export function updateText(kind: string, body: string): string {
  if (kind !== 'STATUS') return body
  const m = /^([A-Z_]+) to ([A-Z_]+)(: [\s\S]*)?$/.exec(body)
  if (!m) return body
  return `${recordStatusLabel(m[1])} to ${recordStatusLabel(m[2]).toLowerCase()}${m[3] ?? ''}`
}

export interface RecordDraft {
  kind: RecordKind; title: string; severity: string; changeType: string; risk: string
  plannedStart: string; plannedEnd: string; approverId: string; implementationPlan: string; backoutPlan: string; testPlan: string
}

/** What is wrong with a new record, or null when it can be saved. A change's full plan is checked later, when it is submitted. */
export function validateRecordDraft(d: RecordDraft): string | null {
  if (!d.title.trim()) return 'Give it a title.'
  if (d.title.trim().length > 200) return 'The title can be at most 200 characters.'
  if (d.kind === 'MAJOR_INCIDENT' && !['SEV1', 'SEV2', 'SEV3'].includes(d.severity)) return 'Choose how severe the incident is.'
  if (d.kind === 'CHANGE') {
    if (d.plannedStart && d.plannedEnd && new Date(d.plannedEnd) <= new Date(d.plannedStart)) return 'The planned end must be after the planned start.'
  }
  return null
}

/** The note a move needs before it is sent, or null when none is needed. Mirrors the server so the person is asked up front. */
export function transitionNeeds(kind: string, from: string, to: string): string | null {
  if (kind === 'CHANGE' && (to === 'FAILED' || to === 'CANCELLED')) return 'Say what happened.'
  if (kind === 'MAJOR_INCIDENT' && from === 'DECLARED' && to === 'CLOSED') return 'Say why this is being closed without a resolution.'
  return null
}

/** "3 tickets" or "3 tickets (1 you cannot see)". */
export function linkedTicketsLabel(shown: number, hidden: number): string {
  const total = shown + hidden
  const base = total === 1 ? '1 ticket' : `${total} tickets`
  return hidden > 0 ? `${base} (${hidden} you cannot see)` : base
}

export function conflictsLabel(numbers: string[]): string | null {
  return numbers.length === 0 ? null : `Overlaps with ${numbers.join(', ')}`
}

export function toLocalInput(iso: string | null | undefined): string {
  if (!iso) return ''
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return ''
  const p = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}`
}

export function fromLocalInput(v: string): string | null {
  if (!v) return null
  const d = new Date(v)
  return Number.isNaN(d.getTime()) ? null : d.toISOString()
}

// ── Reports ──────────────────────────────────────────────────────────────────

const isoDay = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`

/** The last `days` days ending today, as yyyy-mm-dd strings (both ends included). */
export function presetRange(days: number, today: Date = new Date()): { from: string; to: string } {
  const from = new Date(today.getFullYear(), today.getMonth(), today.getDate() - (days - 1))
  return { from: isoDay(from), to: isoDay(today) }
}

/** What is wrong with a report period, or null. Mirrors the server so the person is told before asking. */
export function reportPeriodProblem(from: string, to: string, today: Date = new Date()): string | null {
  if (!from || !to) return 'Choose a start and an end date.'
  if (to < from) return 'The end date cannot be before the start date.'
  if (to > isoDay(today)) return 'The end date cannot be in the future.'
  const ms = new Date(to).getTime() - new Date(from).getTime()
  if (ms / 86_400_000 > 365) return 'A report can cover at most 366 days.'
  return null
}

export function hoursLabel(h: number | null | undefined): string {
  if (h === null || h === undefined) return '—'
  if (h < 1) return `${Math.round(h * 60)} min`
  if (h < 48) return `${h.toFixed(1)} h`
  return `${(h / 24).toFixed(1)} days`
}

export function percentLabel(p: number | null | undefined): string {
  return p === null || p === undefined ? '—' : `${p}%`
}

/** Width of a bar as a whole percent of the widest, never invisible for a non-zero value. */
export function barPercent(value: number, max: number): number {
  if (max <= 0 || value <= 0) return 0
  return Math.max(2, Math.round((value / max) * 100))
}

// ── Automation rules ─────────────────────────────────────────────────────────

export const AUTOMATION_TRIGGERS: { value: string; label: string }[] = [
  { value: 'TICKET_CREATED', label: 'A ticket is created' },
  { value: 'CUSTOMER_REPLIED', label: 'A customer replies' },
  { value: 'STATUS_CHANGED', label: 'A ticket changes status' },
]

export const AUTOMATION_ACTIONS: { value: string; label: string }[] = [
  { value: 'ASSIGN_USER', label: 'Assign to a person' },
  { value: 'ASSIGN_TEAM', label: 'Put in a team' },
  { value: 'SET_CATEGORY', label: 'Set the category' },
  { value: 'SET_PRIORITY', label: 'Set the priority' },
  { value: 'ADD_NOTE', label: 'Add an internal note' },
]

export interface AutomationAction { type: string; userId?: string | null; teamId?: string | null; categoryId?: string | null; priority?: string | null; text?: string | null }
export interface AutomationDraft {
  name: string; trigger: string; channel: string; ticketType: string; priority: string; categoryId: string
  textContains: string; newStatus: string; actions: AutomationAction[]
}

export function triggerLabel(trigger: string): string {
  return AUTOMATION_TRIGGERS.find(t => t.value === trigger)?.label ?? trigger
}

/** The first problem with an action, or null. */
export function automationActionProblem(a: AutomationAction): string | null {
  switch (a.type) {
    case 'ASSIGN_USER': return a.userId ? null : 'Choose who the ticket is assigned to.'
    case 'ASSIGN_TEAM': return a.teamId ? null : 'Choose which team the ticket goes to.'
    case 'SET_CATEGORY': return a.categoryId ? null : 'Choose the category.'
    case 'SET_PRIORITY': return ['LOW', 'NORMAL', 'HIGH', 'URGENT'].includes(a.priority ?? '') ? null : 'Choose a priority.'
    case 'ADD_NOTE': return (a.text ?? '').trim() ? ((a.text ?? '').trim().length > 2000 ? 'The note can be at most 2000 characters.' : null) : 'Write the note.'
    default: return 'Choose what the rule should do.'
  }
}

/** The first problem with a rule being saved, or null. Mirrors the server. */
export function validateAutomation(d: AutomationDraft): string | null {
  if (!d.name.trim()) return 'Give the rule a name.'
  if (d.name.trim().length > 100) return 'The name can be at most 100 characters.'
  if (!AUTOMATION_TRIGGERS.some(t => t.value === d.trigger)) return 'Choose when the rule runs.'
  if (d.newStatus && d.trigger !== 'STATUS_CHANGED') return 'A status condition only applies when the trigger is a status change.'
  if (d.textContains.trim().length > 100) return 'The text to look for can be at most 100 characters.'
  if (d.actions.length === 0) return 'A rule needs at least one action.'
  if (d.actions.length > 5) return 'A rule can have at most 5 actions.'
  const seen = new Set<string>()
  for (const a of d.actions) {
    const p = automationActionProblem(a)
    if (p) return p
    if (a.type !== 'ADD_NOTE' && seen.has(a.type)) return 'Each kind of action can only be used once in a rule (except notes).'
    seen.add(a.type)
  }
  return null
}

/** "when priority is HIGH and the text contains 'printer'" or "for every ticket". */
export function conditionSummary(c: { channel?: string | null; ticketType?: string | null; priority?: string | null; textContains?: string | null; newStatus?: string | null; hasCategory?: boolean }): string {
  const parts: string[] = []
  if (c.channel) parts.push(`channel is ${c.channel.toLowerCase()}`)
  if (c.ticketType) parts.push(`type is ${c.ticketType.toLowerCase()}`)
  if (c.priority) parts.push(`priority is ${c.priority.toLowerCase()}`)
  if (c.hasCategory) parts.push('it has a set category')
  if (c.newStatus) parts.push(`the new status is ${c.newStatus.toLowerCase().replace(/_/g, ' ')}`)
  if (c.textContains) parts.push(`the text contains "${c.textContains}"`)
  return parts.length === 0 ? 'for every ticket' : `when ${parts.join(' and ')}`
}

export function outcomeLabel(outcome: string): string {
  return outcome === 'OK' ? 'Done' : outcome === 'PARTIAL' ? 'Partly done' : 'Failed'
}
