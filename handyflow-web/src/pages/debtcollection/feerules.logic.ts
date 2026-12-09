// Pure helpers for the fee rules screen.

export const METHOD_LABEL: Record<string, string> = { FIXED: "Fixed amount", PERCENT_OF_OUTSTANDING: "Percentage of the amount outstanding" }
export const STATUS_LABEL: Record<string, string> = { DRAFT: "Draft, not usable yet", APPROVED: "Approved", SUPERSEDED: "Replaced by a newer version", RETIRED: "Retired" }

export interface FeeRuleForm {
  code: string; description: string; calcMethod: string; fixedAmount: string; percentOfOutstanding: string
  maxPerCase: string; maxChargesPerMonth: string; effectiveFrom: string; effectiveTo: string; legalBasisNote: string
}
export const EMPTY_RULE: FeeRuleForm = { code: "", description: "", calcMethod: "FIXED", fixedAmount: "", percentOfOutstanding: "", maxPerCase: "", maxChargesPerMonth: "", effectiveFrom: "", effectiveTo: "", legalBasisNote: "" }

/** Why the rule cannot be drafted yet, or null. */
export function ruleProblem(f: FeeRuleForm): string | null {
  if (f.code.trim() === "") return "Give the fee a short code, for example LETTER_FEE."
  if (f.description.trim() === "") return "Describe the fee."
  if (f.calcMethod === "FIXED" && !(Number(f.fixedAmount) > 0)) return "Enter the fixed amount (more than zero)."
  if (f.calcMethod === "PERCENT_OF_OUTSTANDING") {
    const p = Number(f.percentOfOutstanding)
    if (!(p > 0 && p <= 100)) return "Enter a percentage between 0 and 100."
  }
  if (f.maxPerCase !== "" && !(Number(f.maxPerCase) > 0)) return "The most that can be charged per case must be more than zero."
  if (f.maxChargesPerMonth !== "") {
    const n = Number(f.maxChargesPerMonth)
    if (!(Number.isInteger(n) && n >= 1)) return "Charges per month must be a whole number, at least 1."
  }
  if (!f.effectiveFrom) return "Enter the date the fee takes effect."
  if (f.effectiveTo && f.effectiveTo < f.effectiveFrom) return "The end date cannot be before the start date."
  if (f.legalBasisNote.trim() === "") return "Say why this fee is lawful and under which rules. This is required."
  return null
}

export const canApprove = (status: string) => status === "DRAFT"
export const canRetire = (status: string) => status === "APPROVED"
export const reasonProblem = (r: string) => r.trim() ? null : "Give a reason."

/** "R 150.00" or "5% of the amount outstanding". */
export function amountText(r: { calcMethod: string; fixedAmount?: number | null; percentOfOutstanding?: number | null }): string {
  if (r.calcMethod === "FIXED") return `R ${Number(r.fixedAmount ?? 0).toFixed(2)}`
  return `${Number(r.percentOfOutstanding ?? 0)}% of the amount outstanding`
}
