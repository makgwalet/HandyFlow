// Labels and small helpers for the risk register and control library. The back end works out scores and ratings; this only labels them.

export const RISK_CATEGORIES = [
  { value: "STRATEGIC", label: "Strategic" }, { value: "OPERATIONAL", label: "Operational" }, { value: "FINANCIAL", label: "Financial" },
  { value: "COMPLIANCE", label: "Compliance" }, { value: "TECHNOLOGY", label: "Technology" }, { value: "FRAUD", label: "Fraud" },
  { value: "REPUTATIONAL", label: "Reputational" }, { value: "OTHER", label: "Other" },
]
export const CONTROL_TYPES = [{ value: "PREVENTIVE", label: "Preventive" }, { value: "DETECTIVE", label: "Detective" }, { value: "CORRECTIVE", label: "Corrective" }]
export const CONTROL_NATURES = [{ value: "MANUAL", label: "Manual" }, { value: "AUTOMATED", label: "Automated" }, { value: "HYBRID", label: "Hybrid" }]
export const CONTROL_FREQUENCIES = [
  { value: "CONTINUOUS", label: "Continuous" }, { value: "DAILY", label: "Daily" }, { value: "WEEKLY", label: "Weekly" }, { value: "MONTHLY", label: "Monthly" },
  { value: "QUARTERLY", label: "Quarterly" }, { value: "ANNUALLY", label: "Annually" }, { value: "AD_HOC", label: "Ad hoc" },
]

export const labelOf = (list: { value: string; label: string }[], value?: string | null) => list.find(x => x.value === value)?.label ?? value ?? ""

/** The five levels offered for likelihood and impact. */
export const SCALE = [1, 2, 3, 4, 5]
export const SCALE_LABELS: Record<number, string> = { 1: "1 · Very low", 2: "2 · Low", 3: "3 · Medium", 4: "4 · High", 5: "5 · Very high" }

/** The same bands as the server: 1-4 low, 5-9 medium, 10-16 high, 17-25 critical. Used for the live preview in the form. */
export function ratingOf(likelihood: number, impact: number): string {
  const s = likelihood * impact
  return s >= 17 ? "CRITICAL" : s >= 10 ? "HIGH" : s >= 5 ? "MEDIUM" : "LOW"
}

/** Turns the risk form into the request body. Blank residual fields mean "not assessed". */
export function riskPayload(f: { universeEntryId: string; title: string; description: string; category: string; ownerId: string;
  likelihood: number; impact: number; residualLikelihood: string; residualImpact: string; status: string }) {
  const both = f.residualLikelihood && f.residualImpact
  return {
    universeEntryId: f.universeEntryId || null, title: f.title, description: f.description || null, category: f.category,
    ownerId: f.ownerId || null, likelihood: f.likelihood, impact: f.impact,
    residualLikelihood: both ? Number(f.residualLikelihood) : null, residualImpact: both ? Number(f.residualImpact) : null, status: f.status,
  }
}

/** One line for a risk's control cover. */
export function coverLabel(activeControlCount: number, unmitigated: boolean): string {
  if (unmitigated) return "No active control"
  if (activeControlCount === 0) return "No control linked"
  return activeControlCount === 1 ? "1 control" : `${activeControlCount} controls`
}
