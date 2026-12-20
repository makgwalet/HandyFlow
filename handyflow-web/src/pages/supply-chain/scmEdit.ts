// SC-4b: checks and request bodies for the supplier edit form, invoice coding and new stock locations. Pure.

export interface SupplierEditForm {
  name: string; contactName: string; contactEmail: string; contactPhone: string
  bbbeeLevel: string; bbbeeExpiry: string; paymentTermsDays: string; notes: string
}

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

export function supplierEditProblem(f: SupplierEditForm): string | null {
  if (!f.name.trim()) return "The supplier needs a name"
  if (f.contactEmail.trim() && !EMAIL.test(f.contactEmail.trim())) return "That email address does not look right"
  if (f.bbbeeLevel.trim()) {
    const n = Number(f.bbbeeLevel)
    if (!Number.isInteger(n) || n < 1 || n > 8) return "The B-BBEE level must be a whole number from 1 to 8"
  }
  if (f.paymentTermsDays.trim()) {
    const n = Number(f.paymentTermsDays)
    if (!Number.isInteger(n) || n < 0 || n > 365) return "Payment terms must be 0 to 365 days"
  }
  return null
}

/** Only what was filled in. The status is never sent: it changes through the lifecycle moves, with a reason. */
export function supplierEditBody(f: SupplierEditForm) {
  const t = (s: string) => (s.trim() === "" ? undefined : s.trim())
  return {
    name: t(f.name), contactName: t(f.contactName), contactEmail: t(f.contactEmail), contactPhone: t(f.contactPhone),
    bbbeeLevel: f.bbbeeLevel.trim() ? Number(f.bbbeeLevel) : undefined, bbbeeExpiry: t(f.bbbeeExpiry),
    paymentTermsDays: f.paymentTermsDays.trim() ? Number(f.paymentTermsDays) : undefined, notes: t(f.notes),
  }
}

export function codingProblem(department: string, costCentre: string, projectRef: string): string | null {
  if (!department.trim() && !costCentre.trim() && !projectRef.trim()) return "Fill in a department, a cost centre or a project"
  if ([department, costCentre, projectRef].some((x) => x.trim().length > 100)) return "Each code can be at most 100 characters"
  return null
}

export const LOCATION_TYPES = ["WAREHOUSE", "SITE", "VEHICLE", "STORE", "VIRTUAL"] as const
export function locationProblem(name: string, type: string): string | null {
  if (!name.trim()) return "Give the location a name"
  if (name.trim().length > 100) return "The name can be at most 100 characters"
  if (!(LOCATION_TYPES as readonly string[]).includes(type)) return "Choose a location type"
  return null
}

/** Scorecard grade (A to D) in words. */
export const ratingLabel = (r?: string | null) => ({ A: "A: excellent", B: "B: good", C: "C: needs watching", D: "D: poor" } as Record<string, string>)[r ?? ""] ?? "Not enough data yet"
export const pct = (n?: number | null) => (n == null ? "—" : `${Math.round(n)}%`)
