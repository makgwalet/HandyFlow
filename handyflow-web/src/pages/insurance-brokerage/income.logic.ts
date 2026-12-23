// Wording and checks for the income report. It only shows sums of amounts already recorded. Nothing here records outgoings, so there is no net
// result or margin, and nothing is posted. The server decides who may see it; this saves a round trip and words the screen.
export const MAX_DAYS = 3660

export const COLUMNS = [
  ["INSURER_COMMISSION", "Insurer commission"],
  ["CLIENT_COMMISSION_PAID", "Commission paid by clients"],
  ["FEE_CHARGED", "Fees charged"],
  ["FEE_PAID", "Fees paid"],
  ["FEE_WAIVED", "Fees waived"],
  ["CLAWBACK", "Clawbacks"],
  ["EXPECTED", "Expected commission"],
  ["EXPECTED_RECEIVED", "Matched to expected"],
] as const

export const GROUPS = [["byInsurer", "By insurer"], ["byClient", "By client"], ["byAdviser", "By adviser"], ["byBranch", "By branch"]] as const
export const NOT_A_PROFIT_NOTE = "These are sums of what has been recorded. No costs are recorded here, so there is no profit or margin figure."

export function rangeProblem(from: string, to: string): string | null {
  if (!from || !to) return "Choose the dates to report on"
  if (to < from) return "The end date cannot be before the start date"
  const days = Math.round((Date.parse(to) - Date.parse(from)) / 86400000)
  if (days >= MAX_DAYS) return "Choose a range of ten years or less"
  return null
}

/** From 1 January of this year up to today. */
export function defaultRange(today: string): { from: string; to: string } {
  return { from: `${today.slice(0, 4)}-01-01`, to: today }
}

export interface IncomeRow { id: string | null; name: string | null; totals: Record<string, number>; notYetReceived: number }

export function amountOf(totals: Record<string, number> | undefined, kind: string): number {
  const v = totals?.[kind]
  return typeof v === "number" && Number.isFinite(v) ? v : 0
}

/** The name to show for a row. A missing id means the amounts have no client, insurer or adviser attached. */
export function rowLabel(groupKey: string, row: { id: string | null; name: string | null }, people: { id: string; name: string }[]): string {
  if (!row.id) return groupKey === "byAdviser" ? "No adviser set" : groupKey === "byBranch" ? "No branch set" : groupKey === "byInsurer" ? "No insurer (not tied to a policy)" : "No client"
  if (groupKey === "byAdviser") return people.find(p => p.id === row.id)?.name ?? "Another user"
  return row.name ?? "Unknown"
}

/** Expected less matched, for the whole report. A negative figure means more was matched than was expected. */
export function receivedLine(totals: Record<string, number>): string {
  const gap = amountOf(totals, "EXPECTED") - amountOf(totals, "EXPECTED_RECEIVED")
  if (amountOf(totals, "EXPECTED") === 0 && amountOf(totals, "EXPECTED_RECEIVED") === 0) return "No expected commission in this range."
  const abs = Math.abs(gap).toFixed(2)
  return gap > 0 ? `${abs} of the expected commission has not been matched to a statement yet.` : gap < 0 ? `${abs} more was matched than was expected.` : "All expected commission has been matched."
}

export function emptyLine(rows: IncomeRow[]): string {
  return rows.length === 0 ? "Nothing was recorded in this range." : ""
}
