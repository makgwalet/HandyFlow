// Legal entities and business units. The server checks everything; this only helps a person fill the form in.

export interface TaxRef { country: string; type: string; reference: string }
export interface LegalEntity {
  id: string; organisationId: string; legalName: string; tradingName: string | null; entityType: string; registrationCountry: string | null
  registrationNumber: string | null; taxReferences: TaxRef[]; incorporationDate: string | null; status: string; parentEntityId: string | null
}
export interface BusinessUnit { id: string; legalEntityId: string; parentUnitId: string | null; name: string; code: string | null; status: string }

export const ENTITY_TYPES = ["COMPANY", "PARTNERSHIP", "TRUST", "SOLE_PROPRIETOR", "BRANCH", "JOINT_VENTURE", "NON_PROFIT", "PUBLIC_BODY", "OTHER"] as const
const TYPE_LABELS: Record<string, string> = {
  COMPANY: "Company", PARTNERSHIP: "Partnership", TRUST: "Trust", SOLE_PROPRIETOR: "Sole proprietor", BRANCH: "Branch", JOINT_VENTURE: "Joint venture",
  NON_PROFIT: "Non-profit", PUBLIC_BODY: "Public body", OTHER: "Other",
}
export const typeLabel = (t: string) => TYPE_LABELS[t] ?? t

const STATUS_LABELS: Record<string, string> = { ACTIVE: "Active", DORMANT: "Dormant", DISSOLVED: "Dissolved", SOLD: "Sold" }
export const statusLabel = (s: string) => STATUS_LABELS[s] ?? s

/** The statuses an entity can move to from where it is. Dissolved and sold are final. */
export const nextStatuses = (from: string): string[] =>
  from === "ACTIVE" ? ["DORMANT", "DISSOLVED", "SOLD"] : from === "DORMANT" ? ["ACTIVE", "DISSOLVED", "SOLD"] : []

export const cleanCountry = (s: string) => s.trim().toUpperCase()

export interface EntityForm { legalName: string; entityType: string; country: string; registrationNumber: string; vat: string }

/** The first thing wrong with the form, or null. */
export const formProblem = (f: EntityForm): string | null => {
  if (!f.legalName.trim()) return "Enter the legal name."
  const c = cleanCountry(f.country)
  if (c && !/^[A-Z]{2}$/.test(c)) return "The country is a two-letter code such as ZA, GB or KE."
  if (f.registrationNumber.trim() && !c) return "A registration number needs the country that issued it."
  if (f.vat.trim() && !c) return "A tax reference needs the country."
  return null
}

/** The request body; the VAT number, when given, is sent as a tax reference of the same country. */
export const toBody = (f: EntityForm) => {
  const c = cleanCountry(f.country)
  return {
    legalName: f.legalName.trim(), entityType: f.entityType, registrationCountry: c || null, registrationNumber: f.registrationNumber.trim() || null,
    taxReferences: f.vat.trim() ? [{ country: c, type: "VAT", reference: f.vat.trim() }] : [],
  }
}

export const registrationText = (e: LegalEntity) =>
  e.registrationNumber ? `${e.registrationCountry ?? ""} ${e.registrationNumber}`.trim() : e.registrationCountry ?? "No registration number"

export const unitsOf = (units: BusinessUnit[], entityId: string) => units.filter(u => u.legalEntityId === entityId)

// ---- who is assigned to what -------------------------------------------------------------------------------------------------------------------

export interface Assignment { id: string; userId: string; userName: string; scopeType: string; scopeId: string; scopeName: string | null; roleLabel: string | null }
export interface ScopeChoice { type: "ORGANISATION" | "LEGAL_ENTITY" | "BUSINESS_UNIT"; id: string; label: string }

export const SCOPE_LABEL: Record<string, string> = { ORGANISATION: "Whole organisation", LEGAL_ENTITY: "Whole legal entity", BUSINESS_UNIT: "Business unit" }

/** The scopes one can assign to under a legal entity: the entity itself, then each of its active units. */
export const scopeChoices = (e: LegalEntity, units: BusinessUnit[]): ScopeChoice[] => [
  { type: "LEGAL_ENTITY", id: e.id, label: "Whole legal entity" },
  ...unitsOf(units, e.id).filter(u => u.status === "ACTIVE").map(u => ({ type: "BUSINESS_UNIT" as const, id: u.id, label: u.name })),
]

/** The assignments that sit on any of the given scopes, by scope id. */
export const assignmentsOn = (all: Assignment[], scopeIds: string[]): Assignment[] => all.filter(a => scopeIds.includes(a.scopeId))

export const assignmentText = (a: Assignment) =>
  `${a.userName}${a.roleLabel ? ` (${a.roleLabel})` : ""} · ${a.scopeType === "BUSINESS_UNIT" ? (a.scopeName ?? "Business unit") : SCOPE_LABEL[a.scopeType] ?? a.scopeType}`

/** The first thing wrong with a new assignment, or null. */
export const assignProblem = (userId: string, scope: ScopeChoice | undefined, existing: Assignment[]): string | null => {
  if (!userId) return "Choose a person."
  if (!scope) return "Choose what they are assigned to."
  if (existing.some(a => a.userId === userId && a.scopeType === scope.type && a.scopeId === scope.id)) return "That person is already assigned there."
  return null
}
