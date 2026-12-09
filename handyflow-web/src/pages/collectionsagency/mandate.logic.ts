// Pure helpers for the client mandate screen.

export interface MandateForm {
  startDate: string; endDate: string; scopeNote: string; minSettlementPct: string
  maxPlanMonths: string; enforced: boolean; documentReference: string
}
export const EMPTY_MANDATE: MandateForm = { startDate: "", endDate: "", scopeNote: "", minSettlementPct: "", maxPlanMonths: "", enforced: false, documentReference: "" }

export const STATUS_LABEL: Record<string, string> = {
  NOT_STARTED: "Not started yet", ACTIVE: "In force", EXPIRING_SOON: "Ends within 30 days", EXPIRED: "Expired",
}

/** Why the mandate cannot be saved yet, or null. */
export function mandateProblem(f: MandateForm): string | null {
  if (!f.startDate) return "Enter the date the mandate starts."
  if (f.endDate && f.endDate < f.startDate) return "The end date cannot be before the start date."
  if (f.minSettlementPct !== "") {
    const p = Number(f.minSettlementPct)
    if (!(p > 0 && p <= 100)) return "The minimum settlement must be more than 0 and at most 100 percent."
  }
  if (f.maxPlanMonths !== "") {
    const n = Number(f.maxPlanMonths)
    if (!(Number.isInteger(n) && n >= 1)) return "The longest payment plan must be a whole number of months, at least 1."
  }
  if (f.enforced && f.documentReference.trim() === "") return "Give the reference of the signed mandate before enforcing it."
  return null
}

export function toPayload(f: MandateForm) {
  return {
    startDate: f.startDate, endDate: f.endDate || null, scopeNote: f.scopeNote.trim() || null,
    minSettlementPct: f.minSettlementPct === "" ? null : Number(f.minSettlementPct),
    maxPlanMonths: f.maxPlanMonths === "" ? null : Number(f.maxPlanMonths),
    enforced: f.enforced, documentReference: f.documentReference.trim() || null,
  }
}

export function fromMandate(m: any): MandateForm {
  return {
    startDate: m.startDate ?? "", endDate: m.endDate ?? "", scopeNote: m.scopeNote ?? "",
    minSettlementPct: m.minSettlementPct == null ? "" : String(m.minSettlementPct),
    maxPlanMonths: m.maxPlanMonths == null ? "" : String(m.maxPlanMonths),
    enforced: !!m.enforced, documentReference: m.documentReference ?? "",
  }
}
