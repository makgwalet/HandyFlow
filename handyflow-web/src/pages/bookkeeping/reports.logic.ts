// Client reports: the shapes the server returns and the small rules the screen needs.
export type RLine = { code: string; name: string; amount: number }
export type RSection = { lines: RLine[]; total: number }
export type Report = {
  from: string; to: string; draftJournalsInRange: number
  report: {
    trial: { rows: { code: string; name: string; debit: number; credit: number }[]; totalDebit: number; totalCredit: number; balanced: boolean }
    pnl: { revenue: RSection; expenses: RSection; netProfit: number }
    sheet: { assets: RSection; liabilities: RSection; equity: RSection; unclosedProfit: number; totalEquityAndLiabilities: number; balanced: boolean }
  }
}

const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`

/** The first of January this year to today. The practice can change both dates. */
export const defaultRange = (today: Date): [string, string] => [`${today.getFullYear()}-01-01`, iso(today)]

export const rangeProblem = (from: string, to: string): string | null =>
  !from || !to ? "Choose the dates the report runs from and to." : to < from ? "The report cannot end before it starts." : null

export const resultWord = (netProfit: number) => (netProfit < 0 ? "Net loss" : "Net profit")

export const draftsNote = (n: number) =>
  n > 0 ? `${n} draft ${n === 1 ? "journal is" : "journals are"} not in these figures. Only posted journals count.` : null
