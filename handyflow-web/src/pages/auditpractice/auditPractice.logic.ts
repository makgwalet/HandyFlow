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
