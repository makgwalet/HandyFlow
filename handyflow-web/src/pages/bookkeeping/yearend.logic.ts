// Financial year end: the shapes the server returns and the small rules the screen needs.
export type YearEnd = {
  yearEndMonth: number | null; endYear: number | null; from: string | null; to: string | null
  revenue: number; expenses: number; netProfit: number
  warnings: string[]; problem: string | null; canDraft: boolean; closingNumber: string | null; retainedEarningsCode: string
}

export const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]

export const monthName = (m: number | null | undefined) => (m != null && m >= 1 && m <= 12 ? MONTHS[m - 1] : "")

export const yearEndMonthProblem = (m: number | null) => (m == null || m < 1 || m > 12 ? "Choose the month the financial year ends." : null)

export const monthBody = (m: number) => ({ month: m })
export const closingBody = (endYear: number | null) => (endYear == null ? {} : { endYear })

export const resultWord = (netProfit: number) => (netProfit < 0 ? "Net loss" : "Net profit")

export const draftedMessage = (entryNumber?: string | null) =>
  `Closing journal${entryNumber ? " " + entryNumber : ""} drafted. Open Journals to check and post it, then close the months in the usual way.`
