// Pure rules for the Clinic reports screen (patch 1004): the report list, the default period, the period check (the same limits as the
// server's) and how a cell is shown. The figures themselves always come from the server.

export interface ReportTable { key: string; title: string; columns: string[]; rows: (string | number | null)[][]; notes: string[] }

export const REPORTS = [
  { key: "takings", label: "Takings", about: "Money received each day: patient payments by method, scheme payments, reversals and money handed back.", usesPeriod: true },
  { key: "claim-outcomes", label: "Claim outcomes", about: "Claims submitted in the period, by scheme, and where each stands today.", usesPeriod: true },
  { key: "activity", label: "Practice activity", about: "Appointments and signed visits per practitioner in the period.", usesPeriod: true },
  { key: "debtors", label: "Debtors by scheme", about: "What each scheme still owes on open claims, as at today.", usesPeriod: false },
] as const

export type ReportKey = typeof REPORTS[number]["key"]

export const MAX_DAYS = 366

/** Columns that hold money, per report (the server sends numbers; these are shown with two decimals and an R). */
export const MONEY_COLUMNS: Record<string, string[]> = {
  takings: ["Cash", "Card", "EFT", "Scheme payments", "Payments reversed", "Handed back to patients"],
  "claim-outcomes": ["Scheme portion"],
  activity: [],
  debtors: ["Scheme portion", "Paid", "Written off", "Credited", "Still owed"],
}

const two = (n: number) => String(n).padStart(2, "0")
/** A date as YYYY-MM-DD in the browser's own day. */
export const isoDay = (d: Date) => `${d.getFullYear()}-${two(d.getMonth() + 1)}-${two(d.getDate())}`

/** The first day of this month to today. */
export function defaultPeriod(now: Date): { from: string; to: string } {
  return { from: isoDay(new Date(now.getFullYear(), now.getMonth(), 1)), to: isoDay(now) }
}

/** What is wrong with the period, in plain words, or "" when it is fine. */
export function periodProblem(from: string, to: string): string {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(from) || !/^\d{4}-\d{2}-\d{2}$/.test(to)) return "Choose the first and last day of the report."
  if (to < from) return "The first day cannot be after the last day."
  const days = Math.round((Date.parse(to + "T00:00:00Z") - Date.parse(from + "T00:00:00Z")) / 86_400_000) + 1
  if (days > MAX_DAYS) return `A report can cover at most ${MAX_DAYS} days. Choose a shorter period.`
  return ""
}

export const formatMoney = (n: number) => "R " + n.toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })

/** How one cell is shown; money columns get two decimals, other numbers are whole. */
export function formatCell(report: string, column: string, v: string | number | null): string {
  if (v === null || v === undefined) return ""
  if (typeof v === "number") return (MONEY_COLUMNS[report] ?? []).includes(column) ? formatMoney(v) : v.toLocaleString("en-ZA")
  return v
}

export const isNumberCell = (v: string | number | null) => typeof v === "number"

/** The query string for the report and its CSV; reports that ignore the period get none. */
export function reportParams(key: string, from: string, to: string): Record<string, string> {
  const r = REPORTS.find(x => x.key === key)
  return r?.usesPeriod ? { from, to } : {}
}

/** Where the server sends the CSV from. */
export const csvUrl = (key: string) => `/api/v1/clinic/reports/${key}/csv`
export const reportUrl = (key: string) => `/api/v1/clinic/reports/${key}`
