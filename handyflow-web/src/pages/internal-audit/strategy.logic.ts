// The multi-year strategy: which audit areas are to be covered in which year, checked against the annual plans. The server decides.

export interface StrategyRow { id: string; name: string; startYear: number; endYear: number; objectives: string | null; status: string; approvedBy: string | null; approvedAt: string | null }
export interface AreaRow { universeEntryId: string; name: string; risk: string | null; strategyYears: number[]; plannedYears: number[]; flags: string[] }
export interface StrategyDetail { strategy: StrategyRow; areas: AreaRow[]; summary: { areas: number; highRiskNotInStrategy: number; missedYears: number }; notice: string }

export const MAX_YEARS = 5

export const yearsOf = (s: { startYear: number; endYear: number }) => Array.from({ length: s.endYear - s.startYear + 1 }, (_, i) => s.startYear + i)

export const createProblem = (name: string, start: number, end: number): string | null => {
  if (name.trim().length < 3) return "Give the strategy a name of at least 3 characters."
  if (!Number.isInteger(start) || !Number.isInteger(end) || start < 2000 || end > 2200) return "Give years between 2000 and 2200."
  if (end < start) return "The strategy cannot end before it starts."
  return end - start + 1 > MAX_YEARS ? `A strategy covers at most ${MAX_YEARS} years.` : null
}

export const isDraft = (s: StrategyRow) => s.status === "DRAFT"
export const statusLabel = (s: string) => (s === "APPROVED" ? "Approved" : "Draft")

/** What a cell of the grid says for one area and year. */
export const cellState = (a: AreaRow, year: number) => ({ inStrategy: a.strategyYears.includes(year), planned: a.plannedYears.includes(year) })

const FLAGS: Record<string, string> = { NOT_IN_STRATEGY: "Rated high but in no year of the strategy", MISSED_YEAR: "A strategy year has passed with no plan entry" }
export const flagText = (f: string) => FLAGS[f] ?? f

export const summaryText = (d: StrategyDetail) => {
  const { highRiskNotInStrategy: h, missedYears: m } = d.summary
  if (h === 0 && m === 0) return "Nothing to look at: every high rated area is in the strategy and no strategy year has been missed."
  const parts: string[] = []
  if (h) parts.push(h === 1 ? "1 high rated area is in no year" : `${h} high rated areas are in no year`)
  if (m) parts.push(m === 1 ? "1 area has a missed year" : `${m} areas have a missed year`)
  return parts.join("; ") + "."
}

/** Areas to look at first. */
export const orderAreas = (areas: AreaRow[]) => [...areas].sort((a, b) => b.flags.length - a.flags.length || a.name.localeCompare(b.name))
