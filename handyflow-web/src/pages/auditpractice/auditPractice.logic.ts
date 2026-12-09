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
