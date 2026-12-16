// Display helpers for the margin report. A missing percentage means "no cost was known", and is shown as a dash, never 0%.

export interface MarginLine {
  key: string; label: string
  qty: number; revenue: number; unknownCostRevenue: number
  cost: number; margin: number; marginPct: number | null
}

export interface MarginData {
  from: string; to: string; timeZone: string
  items: MarginLine[]; totals: MarginLine
}

export function pct(n: number | null | undefined): string {
  return n == null ? "—" : `${n.toFixed(1)}%`
}

/** One plain sentence on how much of the revenue has a known cost, or null when all of it does. */
export function coverageNote(totals: MarginLine): string | null {
  if (!totals || totals.revenue <= 0 || totals.unknownCostRevenue <= 0) return null
  const share = Math.round((totals.unknownCostRevenue / totals.revenue) * 100)
  return `${share}% of the revenue is on items whose cost was not known when they were sold, so it is left out of the margin.`
}
