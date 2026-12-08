// Monitoring rules written by the company: the form, its checks and its wording. The server decides; these checks only save a round trip.

export interface CustomRule { id: string; code: string; name: string; source: "JOURNAL" | "BANK_PAYMENT"; minAmount: number | null; maxAmount: number | null; textContains: string | null; weekendOnly: boolean; manualOnly: boolean; severity: "HIGH" | "MEDIUM" | "LOW"; enabled: boolean; conditions: string }
export interface RuleForm { name: string; source: "JOURNAL" | "BANK_PAYMENT"; minAmount: string; maxAmount: string; textContains: string; weekendOnly: boolean; manualOnly: boolean; severity: "HIGH" | "MEDIUM" | "LOW" }

export const MAX_RULES = 20
export const SOURCE_LABEL: Record<string, string> = { JOURNAL: "Journals", BANK_PAYMENT: "Bank payments" }
export const SEVERITY_LABEL: Record<string, string> = { HIGH: "High", MEDIUM: "Medium", LOW: "Low" }

export const emptyForm = (): RuleForm => ({ name: "", source: "JOURNAL", minAmount: "", maxAmount: "", textContains: "", weekendOnly: false, manualOnly: false, severity: "MEDIUM" })

export const toForm = (r: CustomRule): RuleForm => ({ name: r.name, source: r.source, minAmount: r.minAmount == null ? "" : String(r.minAmount), maxAmount: r.maxAmount == null ? "" : String(r.maxAmount),
  textContains: r.textContains ?? "", weekendOnly: r.weekendOnly, manualOnly: r.manualOnly, severity: r.severity })

const amount = (t: string) => (t.trim() === "" ? null : Number(t))

/** Null when the form can be saved. */
export const formProblem = (f: RuleForm): string | null => {
  const n = f.name.trim().length
  if (n < 3 || n > 80) return "Give the rule a name of 3 to 80 characters."
  for (const [t, what] of [[f.minAmount, "lowest"], [f.maxAmount, "highest"]] as const) {
    const v = amount(t)
    if (v != null && (!Number.isFinite(v) || v <= 0 || v > 1_000_000_000)) return `The ${what} amount must be above 0 and at most 1,000,000,000.`
  }
  const lo = amount(f.minAmount), hi = amount(f.maxAmount)
  if (lo != null && hi != null && lo > hi) return "The lowest amount cannot be above the highest."
  const words = f.textContains.trim().length
  if (words > 0 && (words < 2 || words > 100)) return "The words to look for must be 2 to 100 characters."
  if (lo == null && hi == null && words === 0 && !f.weekendOnly) return "Add at least one condition: an amount, words to look for, or weekend posting."
  return null
}

export const toRequest = (f: RuleForm, enabled?: boolean) => ({
  name: f.name.trim(), source: f.source, minAmount: amount(f.minAmount), maxAmount: amount(f.maxAmount), textContains: f.textContains.trim() || null,
  weekendOnly: f.weekendOnly, manualOnly: f.source === "JOURNAL" && f.manualOnly, severity: f.severity, ...(enabled === undefined ? {} : { enabled }),
})

export const limitText = (count: number) => (count >= MAX_RULES ? `You have reached the limit of ${MAX_RULES} rules. Remove one to add another.` : `${count} of ${MAX_RULES} rules used.`)
export const ruleSummary = (r: CustomRule) => `${SOURCE_LABEL[r.source]}: ${r.conditions}`

export interface PreviewSample { summary: string; amount: number | null; occurredOn: string | null }
export interface PreviewResult { matches: number; samples: PreviewSample[]; wouldBeCapped: boolean; lookbackDays: number }

/** One sentence on what the rule would have found. */
export const previewText = (p: PreviewResult): string => {
  const days = `in the last ${p.lookbackDays} days`
  if (p.matches === 0) return `Nothing ${days} matches this rule.`
  const n = `${p.matches} item${p.matches === 1 ? "" : "s"} ${days} ${p.matches === 1 ? "matches" : "match"} this rule.`
  return p.wouldBeCapped ? `${n} That is more than a scan files (200), so narrow the rule.` : n
}

