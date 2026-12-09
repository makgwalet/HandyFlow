// Pure helpers for the allocation screen.

export const STRATEGY_LABEL: Record<string, string> = { ROUND_ROBIN: "In turn (round robin)", LEAST_LOADED: "Fewest open cases", LEAST_VALUE: "Lowest portfolio value" }
export const TIER_LABEL: Record<string, string> = { JUNIOR: "Junior", STANDARD: "Standard", SENIOR: "Senior" }
export const SCOPE_LABEL: Record<string, string> = { UNASSIGNED: "Cases with no collector", UNAVAILABLE: "Cases of collectors who are away or inactive", FROM_USER: "Everything held by one collector" }

/** Skills are free-text tags: trimmed, lower-cased, no duplicates, at most 20. */
export function parseSkills(text: string): string[] {
  const out: string[] = []
  for (const raw of text.split(",")) {
    const s = raw.trim().toLowerCase()
    if (s && !out.includes(s)) out.push(s)
  }
  return out.slice(0, 20)
}

export interface CollectorForm { userId: string; userName: string; team: string; tier: string; skills: string; maxOpenCases: string; maxCaseValue: string; maxPortfolioValue: string; awayUntil: string }
export const EMPTY_COLLECTOR: CollectorForm = { userId: "", userName: "", team: "", tier: "STANDARD", skills: "", maxOpenCases: "", maxCaseValue: "", maxPortfolioValue: "", awayUntil: "" }

export function collectorProblem(f: CollectorForm): string | null {
  if (!f.userId) return "Choose the user."
  if (f.userName.trim() === "") return "The collector needs a name."
  if (f.maxOpenCases !== "" && !(Number.isInteger(Number(f.maxOpenCases)) && Number(f.maxOpenCases) >= 0)) return "Open case limit must be a whole number, 0 or more."
  if (f.maxCaseValue !== "" && !(Number(f.maxCaseValue) > 0)) return "The largest single case must be more than zero."
  if (f.maxPortfolioValue !== "" && !(Number(f.maxPortfolioValue) > 0)) return "The portfolio limit must be more than zero."
  return null
}

export interface RuleForm { name: string; ruleOrder: string; minBalance: string; maxBalance: string; minAgeDays: string; maxAgeDays: string; requiredTeam: string; requiredSkill: string; minTier: string; strategy: string }
export const EMPTY_RULE: RuleForm = { name: "", ruleOrder: "10", minBalance: "", maxBalance: "", minAgeDays: "", maxAgeDays: "", requiredTeam: "", requiredSkill: "", minTier: "", strategy: "" }

/** A saved rule as form fields, so it can be edited. Numbers become text; missing values become blank. */
export function ruleToForm(r: any): RuleForm {
  const t = (v: any) => (v === null || v === undefined ? "" : String(v))
  return { name: t(r.name), ruleOrder: t(r.ruleOrder), minBalance: t(r.minBalance), maxBalance: t(r.maxBalance), minAgeDays: t(r.minAgeDays), maxAgeDays: t(r.maxAgeDays),
    requiredTeam: t(r.requiredTeam), requiredSkill: t(r.requiredSkill), minTier: t(r.minTier), strategy: t(r.strategy) }
}

export function ruleProblem(f: RuleForm): string | null {
  if (f.name.trim() === "") return "Name the rule."
  if (!(Number.isInteger(Number(f.ruleOrder)) && Number(f.ruleOrder) >= 0) || f.ruleOrder === "") return "The order must be a whole number, 0 or more."
  if (f.minBalance !== "" && Number(f.minBalance) < 0) return "The smallest balance cannot be negative."
  if (f.minBalance !== "" && f.maxBalance !== "" && Number(f.minBalance) > Number(f.maxBalance)) return "The smallest balance is more than the largest."
  for (const [v, label] of [[f.minAgeDays, "youngest"], [f.maxAgeDays, "oldest"]] as const) {
    if (v !== "" && !(Number.isInteger(Number(v)) && Number(v) >= 0)) return `The ${label} case age must be a whole number of days.`
  }
  if (f.minAgeDays !== "" && f.maxAgeDays !== "" && Number(f.minAgeDays) > Number(f.maxAgeDays)) return "The youngest case age is more than the oldest."
  return null
}

export const scopeProblem = (scope: string, fromUserId: string) =>
  scope === "FROM_USER" && !fromUserId ? "Choose which collector to move cases from." : null

export interface PlanLike { scope: string; assignments: any[]; unallocated: any[] }

/** Applying is allowed only for a plan that was previewed for the same choice and has something to do. */
export function canApply(plan: PlanLike | null, previewedFor: { scope: string; from: string } | null, scope: string, from: string): boolean {
  if (!plan || !previewedFor) return false
  return previewedFor.scope === scope && previewedFor.from === (scope === "FROM_USER" ? from : "") && plan.assignments.length > 0
}

export function planSummary(plan: PlanLike): string {
  const a = plan.assignments.length, u = plan.unallocated.length
  if (a === 0 && u === 0) return "Nothing to allocate."
  return `${a} case${a === 1 ? "" : "s"} would be assigned${u ? `, ${u} could not be placed` : ""}.`
}

export function utilisationText(c: { openCases?: number | null; maxOpenCases?: number | null; utilisationPercent?: number | null }): string {
  if (c.openCases == null) return ""
  return c.maxOpenCases != null ? `${c.openCases} of ${c.maxOpenCases} cases (${c.utilisationPercent ?? 0}%)` : `${c.openCases} cases`
}
