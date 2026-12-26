// Season budgets: what the screen offers and how it reads a line. The server decides (and answers 403/404/409); this only keeps the
// screen from offering buttons that would fail. Mirrors AgBudgetRules on the server.
export type BudgetKind = "SEASON" | "PERIOD"
export type BudgetStatus = "DRAFT" | "APPROVED" | "SUPERSEDED"
export type Category = "REVENUE" | "RECORDED_COSTS" | "LABOUR" | "EQUIPMENT" | "FUEL" | "OTHER_DIRECT"
export type VarianceState = "WITHIN" | "OVER" | "BELOW_PLAN" | "NOT_BUDGETED" | "NOTHING"

export const CATEGORIES: readonly Category[] = ["REVENUE", "RECORDED_COSTS", "LABOUR", "EQUIPMENT", "FUEL", "OTHER_DIRECT"]
export const MAX_AMOUNT = 999999999999.99

export interface BudgetSummary {
  id: string; farmId: string; kind: BudgetKind; seasonId: string | null; seasonName: string | null; periodStart: string | null; periodEnd: string | null; name: string; revision: number; status: BudgetStatus
  preparedBy: string | null; preparedByName: string | null; approvedByName: string | null; approvedAt: string | null; updatedAt: string
}
export interface CategoryResult { category: Category; budget: number | null; actual: number; difference: number; percent: number | null; state: VarianceState }
export interface EnterpriseResult {
  enterpriseId: string | null; enterpriseName: string; categories: CategoryResult[]
  budgetCost: number; actualCost: number; budgetMargin: number; actualMargin: number
}
export interface BudgetLine { enterpriseId: string | null; category: Category; amount: number }
export interface BudgetDetail {
  summary: BudgetSummary; notes: string | null; lines: BudgetLine[]; enterprises: EnterpriseResult[]; total: EnterpriseResult; notesAboutActuals: string[]
}

export const BUDGET_RIGHT = "AGRICULTURE_BUDGET_MANAGE"
/** Seeing a budget needs the finance and invoice rights (the actuals include revenue); writing needs the budget right as well. */
export const budgetRightsOf = (permissions: readonly string[] | null | undefined) => {
  const has = (p: string) => !!permissions?.includes(p)
  const see = has("AGRICULTURE_FINANCE") && has("INVOICE_READ")
  return { see, manage: see && has(BUDGET_RIGHT) && has("AGRICULTURE_READ") }
}
export type BudgetRights = ReturnType<typeof budgetRightsOf>

export const CATEGORY_LABEL: Record<Category, string> = {
  REVENUE: "Revenue", RECORDED_COSTS: "Feed, health, seed and inputs", LABOUR: "Labour", EQUIPMENT: "Equipment", FUEL: "Fuel", OTHER_DIRECT: "Other direct costs",
}
export const STATUS_LABEL: Record<BudgetStatus, string> = { DRAFT: "Draft", APPROVED: "Approved", SUPERSEDED: "Replaced" }
export const STATE_LABEL: Record<VarianceState, string> = {
  WITHIN: "On budget", OVER: "Over budget", BELOW_PLAN: "Below plan", NOT_BUDGETED: "Not budgeted", NOTHING: "",
}
/** Colour to use for a state: only "over" and "below plan" draw the eye. */
export const stateTone = (s: VarianceState): "bad" | "muted" | "ok" => (s === "OVER" || s === "BELOW_PLAN" ? "bad" : s === "NOT_BUDGETED" ? "muted" : "ok")

export type BudgetAction = "editLines" | "approve" | "revise" | "delete"

/** The person who wrote the lines is not offered Approve (the server refuses it too, unless nobody else could approve). */
export function budgetActions(b: Pick<BudgetSummary, "status" | "preparedBy">, r: BudgetRights, userId: string | null | undefined): BudgetAction[] {
  if (!r.manage) return []
  if (b.status === "DRAFT") return b.preparedBy && b.preparedBy === userId ? ["editLines", "delete"] : ["editLines", "approve", "delete"]
  if (b.status === "APPROVED") return ["revise"]
  return []
}

/** Why an amount typed into a cell cannot be saved, or null. An empty cell means "no line". */
export function amountProblem(text: string): string | null {
  const t = text.trim().replace(/\s/g, "").replace(",", ".")
  if (t === "") return null
  if (!/^\d+(\.\d{1,2})?$/.test(t)) return "Enter an amount like 1500 or 1500.50"
  if (Number(t) > MAX_AMOUNT) return "That amount is too large"
  return null
}

export const key = (enterpriseId: string | null, category: Category) => `${enterpriseId ?? "none"}|${category}`

/** Turns the typed grid into the lines to save: empty cells are left out. */
export function linesFromGrid(grid: Record<string, string>): { enterpriseId: string | null; category: Category; amount: number }[] {
  const out: { enterpriseId: string | null; category: Category; amount: number }[] = []
  for (const [k, text] of Object.entries(grid)) {
    const t = text.trim().replace(/\s/g, "").replace(",", ".")
    if (t === "" || amountProblem(t)) continue
    const [e, c] = k.split("|")
    out.push({ enterpriseId: e === "none" ? null : e, category: c as Category, amount: Number(t) })
  }
  return out
}

/** The first thing wrong with the grid, or null. */
export function gridProblem(grid: Record<string, string>): string | null {
  for (const text of Object.values(grid)) { const p = amountProblem(text); if (p) return p }
  return null
}

export const gridFromLines = (lines: BudgetLine[]): Record<string, string> =>
  Object.fromEntries(lines.map(l => [key(l.enterpriseId, l.category), String(l.amount)]))

/** "Used" percentage text for a row. */
export const percentText = (p: number | null) => (p == null ? "—" : `${p.toLocaleString("en-ZA", { maximumFractionDigits: 1 })}%`)

/** The longest date range a period budget may cover, in days (mirrors the server). */
export const MAX_PERIOD_DAYS = 731

export function newBudgetProblem(f: { kind?: BudgetKind; seasonId: string; periodStart?: string; periodEnd?: string; name: string }): string | null {
  if ((f.kind ?? "SEASON") === "PERIOD") {
    if (!f.periodStart || !f.periodEnd) return "Give the start and end dates"
    if (f.periodEnd < f.periodStart) return "The end date cannot be before the start date"
    const days = Math.round((Date.parse(f.periodEnd) - Date.parse(f.periodStart)) / 86400000) + 1
    if (days > MAX_PERIOD_DAYS) return `A date range can cover at most ${MAX_PERIOD_DAYS} days`
  } else if (!f.seasonId) return "Pick the season"
  if (!f.name.trim()) return "Give the budget a name"
  if (f.name.trim().length > 200) return "The name can be at most 200 characters"
  return null
}

/** What a budget covers, in words: its season, or its dates. */
export const coversText = (b: Pick<BudgetSummary, "kind" | "seasonName" | "periodStart" | "periodEnd">) =>
  b.kind === "PERIOD" ? `Livestock, ${b.periodStart ?? "?"} to ${b.periodEnd ?? "?"}` : `Crops, ${b.seasonName ?? "season"}`

/** Newest season first, and within a season the newest revision first. */
export const sortBudgets = (rows: BudgetSummary[]): BudgetSummary[] =>
  [...rows].sort((a, b) => coversText(a).localeCompare(coversText(b)) || b.revision - a.revision)
