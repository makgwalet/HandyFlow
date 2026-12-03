// Risk rule helpers. Mirrors the server checks so people see problems before sending.
export const FACTOR_LABEL: Record<string, string> = {
  FICA_INCOMPLETE: "FICA not marked complete", DOCUMENT_EXPIRED: "A FICA document has expired", NO_VERIFIED_DOCUMENTS: "No verified FICA documents",
  NO_OWNERSHIP_DOCUMENT: "No verified beneficial ownership document", NO_TRUST_DEED: "No verified trust deed", FOREIGN_ENTITY: "Foreign entity",
  NO_TAX_REFERENCE: "No tax reference number", NO_ADDRESS: "No address on file", OVERDUE_DEADLINES_SOME: "Some overdue tax deadlines (1 or 2)",
  OVERDUE_DEADLINES_MANY: "Many overdue tax deadlines (3 or more)", PEP_FOREIGN: "A linked person is a foreign PEP",
  PEP_DOMESTIC_OR_ASSOCIATE: "A linked person is a domestic PEP, or a family member or associate", HIGH_RISK_COUNTRY: "Client country is on the high-risk list",
}
export const STATE_TEXT: Record<string, string> = {
  RISK_RULES_PENDING_APPROVAL: "Pending approval: suggestions use the built-in default weights, which have not been approved",
  APPROVED: "Approved rules are in force",
}
export const STATUS_TEXT: Record<string, string> = { DRAFT: "Draft", SUBMITTED: "Waiting for approval", APPROVED: "Approved", REJECTED: "Rejected" }
export const MAX_POINTS = 10

export interface RuleDraft { effectiveFrom: string; summary: string; points: Record<string, number>; mediumFrom: number; highFrom: number; countries: string }

/** Parses "ir, KP" -> ["IR","KP"]; null when any entry is not two letters. */
export function parseCountries(s: string): string[] | null {
  if (!s.trim()) return []
  const out = new Set<string>()
  for (const c of s.split(",")) { const t = c.trim().toUpperCase(); if (!/^[A-Z]{2}$/.test(t)) return null; out.add(t) }
  return [...out].sort()
}

/** What is wrong with a draft before it is sent; blank when fine. */
export function draftProblem(d: RuleDraft, keys: string[]): string {
  if (!d.effectiveFrom) return "Say the date these rules take effect from."
  if (!d.summary.trim()) return "Add a short summary of what changed."
  if (d.summary.length > 300) return "Keep the summary under 300 characters."
  for (const k of keys) {
    const v = d.points[k]
    if (!Number.isInteger(v) || v < 0 || v > MAX_POINTS) return `Points for "${FACTOR_LABEL[k] ?? k}" must be a whole number from 0 to ${MAX_POINTS}.`
  }
  if (!Number.isInteger(d.mediumFrom) || d.mediumFrom < 1) return "Medium must start at 1 point or more."
  if (!Number.isInteger(d.highFrom) || d.highFrom <= d.mediumFrom) return "High must start above where Medium starts."
  const c = parseCountries(d.countries)
  if (c === null) return "The country list must be two-letter codes separated by commas, for example IR,KP."
  if ((d.points["HIGH_RISK_COUNTRY"] ?? 0) > 0 && c.length === 0) return "Points are given for a high-risk country but no countries are listed."
  return ""
}

/** Factors whose points differ from another set, as "label: 2 -> 4". */
export function changes(from: Record<string, number>, to: Record<string, number>, keys: string[]): string[] {
  return keys.filter(k => (from[k] ?? 0) !== (to[k] ?? 0)).map(k => `${FACTOR_LABEL[k] ?? k}: ${from[k] ?? 0} → ${to[k] ?? 0}`)
}
