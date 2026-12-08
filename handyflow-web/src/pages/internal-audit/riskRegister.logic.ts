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

export const TEST_TYPES = [{ value: "DESIGN", label: "Design" }, { value: "OPERATING", label: "Operating" }]
export const TEST_RESULTS = [{ value: "EFFECTIVE", label: "Effective" }, { value: "PARTLY_EFFECTIVE", label: "Partly effective" }, { value: "INEFFECTIVE", label: "Ineffective" }]
export const MIN_TEST_NOTES = 10

/** One line for how current a control's testing is. */
export function testStatusLabel(status?: string | null, lastTestedOn?: string | null, lastResult?: string | null): string {
  if (!status || status === "NEVER_TESTED") return "Never tested"
  const r = labelOf(TEST_RESULTS, lastResult).toLowerCase()
  return status === "STALE" ? `Last test over a year ago (${r}, ${lastTestedOn})` : `Tested ${lastTestedOn} · ${r}`
}

/** Mirrors the server: a result that is not fully effective needs notes saying what was found. Returns the problem, or null. */
export function testProblem(f: { testType: string; result: string; testedOn: string; sampleSize: string; exceptionsFound: string; notes: string }, today: string): string | null {
  if (!f.testedOn) return "Give the date the control was tested."
  if (f.testedOn > today) return "The date tested cannot be in the future."
  const s = f.sampleSize === "" ? null : Number(f.sampleSize), x = f.exceptionsFound === "" ? null : Number(f.exceptionsFound)
  if ((s !== null && (!Number.isInteger(s) || s < 0)) || (x !== null && (!Number.isInteger(x) || x < 0))) return "Sample size and exceptions must be whole numbers, not negative."
  if (s !== null && x !== null && x > s) return "There cannot be more exceptions than items in the sample."
  if (f.result !== "EFFECTIVE" && f.notes.trim().length < MIN_TEST_NOTES) return `Say what was found (at least ${MIN_TEST_NOTES} characters) when the control is not fully effective.`
  return null
}

export function testPayload(f: { testType: string; result: string; testedOn: string; sampleSize: string; exceptionsFound: string; notes: string }) {
  return {
    testType: f.testType, result: f.result, testedOn: f.testedOn, notes: f.notes.trim() || null,
    sampleSize: f.sampleSize === "" ? null : Number(f.sampleSize), exceptionsFound: f.exceptionsFound === "" ? null : Number(f.exceptionsFound),
  }
}

/** The hint on an audit area when the register rates it above its assessed level. Null when there is nothing to say. */
export function registerHint(u: { registerRiskLevel?: string | null; registerRiskCount?: number; registerHigher?: boolean; currentRiskLevel: string | null }): string | null {
  if (!u.registerHigher || !u.registerRiskLevel) return null
  const n = u.registerRiskCount ?? 0
  const base = `Risk register says ${u.registerRiskLevel} (${n === 1 ? "1 open risk" : `${n} open risks`})`
  return u.currentRiskLevel ? `${base}; assessed ${u.currentRiskLevel}` : `${base}; not yet assessed`
}

// ── Accepting a risk (V1132) ─────────────────────────────────────────────────

export const MIN_ACCEPT_REASON = 20, MAX_ACCEPT_REASON = 500, MAX_ACCEPT_DAYS = 365
export const ACCEPTANCE_REQUIRED_CODE = "ACCEPTANCE_REQUIRED"

export interface AcceptanceRow {
  id: string; riskId: string; riskTitle: string; riskOwnerId: string | null; reason: string; acceptedUntil: string
  requestedBy: string | null; requestedAt: string; status: string; decidedBy: string | null; decisionNote: string | null; separationWaived: boolean
}

const addDays = (iso: string, n: number) => { const d = new Date(`${iso}T00:00:00Z`); d.setUTCDate(d.getUTCDate() + n); return d.toISOString().slice(0, 10) }
export const latestAcceptDate = (today: string) => addDays(today, MAX_ACCEPT_DAYS)

/** Mirrors the server so the form can say what is wrong before it is sent. Dates are YYYY-MM-DD. */
export function acceptanceProblem(riskStatus: string, reason: string, until: string, today: string): string | null {
  if (riskStatus !== "OPEN") return "Only an open risk can be accepted."
  const n = reason.trim().length
  if (n < MIN_ACCEPT_REASON || n > MAX_ACCEPT_REASON) return `The reason must be ${MIN_ACCEPT_REASON} to ${MAX_ACCEPT_REASON} characters.`
  if (!until) return "Say the date the acceptance runs until."
  if (until <= today) return "The acceptance must run until a date after today."
  if (until > latestAcceptDate(today)) return "An acceptance can run for at most a year."
  return null
}

export const acceptanceBody = (f: { reason: string; until: string }) => ({ reason: f.reason.trim(), acceptedUntil: f.until })

/** What to show beside an accepted risk. Risks accepted before the end date was recorded show no date. */
export const acceptedLabel = (status: string, until?: string | null) =>
  status !== "ACCEPTED" ? "" : until ? `Accepted until ${until}` : "Accepted (no end date recorded)"

/** An accepted risk cannot be set back by choosing Accepted on the edit form; the status list only offers it when the risk already has it. */
export const statusChoices = (current: string) => ["OPEN", ...(current === "ACCEPTED" ? ["ACCEPTED"] : []), "CLOSED"]
