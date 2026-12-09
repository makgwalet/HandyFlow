// Practice profitability: effort and revenue per client. There are no staff costs held, so nothing here is a profit figure.
export interface ProfitRow {
  clientId: string | null; clientName: string; hours: number; billableHours: number; timeValue: number; billedValue: number
  unbilledValue: number; writtenOffValue: number; invoiced: number; realisationPct: number | null; revenuePerHour: number | null
}
export interface ProfitReport { from: string; to: string; rows: ProfitRow[]; totals: ProfitRow }

export const isoDay = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`

/** The default range: the 90 days up to today. */
export function defaultRange(today = new Date()): { from: string; to: string } {
  const from = new Date(today); from.setDate(from.getDate() - 90)
  return { from: isoDay(from), to: isoDay(today) }
}

export function rangeProblem(from: string, to: string): string | null {
  if (!from || !to) return "Choose both dates."
  if (to < from) return "The end date is before the start date."
  const days = (new Date(to + "T00:00:00").getTime() - new Date(from + "T00:00:00").getTime()) / 86_400_000
  return days > 800 ? "Choose a range of at most 800 days." : null
}

export const percent = (n: number | null) => (n == null ? "—" : `${n.toFixed(1)}%`)

/** Clients where more than a fifth of billable time's value is still unbilled or written off. */
export function leaking(rows: ProfitRow[]): ProfitRow[] {
  return rows.filter(r => r.timeValue > 0 && (r.unbilledValue + r.writtenOffValue) / r.timeValue > 0.2).sort((a, b) => (b.unbilledValue + b.writtenOffValue) - (a.unbilledValue + a.writtenOffValue))
}
