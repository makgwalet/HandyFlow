// src/pages/hr/equityWorksheets.logic.ts
//
// Two worksheets beside the equity profile: who joined and left in a period, and annual basic pay by level and group. The server works them out.
import { columnLabel, type EquityRow } from "./equity.logic"

export interface EquityMovement { from: string; to: string; columns: string[]; recruitment: EquityRow[]; terminations: EquityRow[]; notes: string[] }
export interface EquityPayGroup { level: string; label: string; column: string | null; count: number; highest: number; lowest: number; mean: number; median: number }
export interface EquityPay { asOf: string; groups: EquityPayGroup[]; notCounted: number; notes: string[] }

export const canSeeEquityPay = (permissions: string[]) =>
  permissions.includes("HR_SENSITIVE_READ") && (permissions.includes("HR_REPORT_READ") || permissions.includes("HR_MANAGE")) &&
  (permissions.includes("PAYROLL_READ") || permissions.includes("PAYROLL_CONFIGURATION_ADMIN"))

export const movementUrl = (from: string, to: string) => `/api/v1/hr/equity/movement?from=${from}&to=${to}`
export const payUrl = (asOf: string) => `/api/v1/hr/equity/pay?asOf=${asOf}`

/** The period a person asked for, or the reason it cannot be used. At most a year, as on the server. */
export function periodProblem(from: string, to: string): string | null {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(from) || !/^\d{4}-\d{2}-\d{2}$/.test(to)) return "Give the first and last day of the period."
  const days = (Date.parse(to) - Date.parse(from)) / 86400000
  if (!(days >= 0)) return "The period must end on or after the day it starts."
  return days > 365 ? "The period is at most one year." : null
}

const cell = (v: string | number) => {
  let s = String(v)
  if (s !== "" && "=+-@\t".includes(s[0]) && typeof v === "string") s = "'" + s
  return /[",\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s
}
const sheet = (lines: (string | number)[][]) => "\uFEFF" + lines.map(l => l.map(cell).join(",")).join("\r\n") + "\r\n"

export function movementCsv(m: EquityMovement): string {
  const head = ["Occupational level", ...m.columns.map(columnLabel), "Total", "Of whom with a disability"]
  const block = (title: string, rows: EquityRow[]): (string | number)[][] => [[title], head, ...rows.map(r => [r.label, ...m.columns.map(c => r.counts[c] ?? 0), r.total, r.disabled])]
  return sheet([...block("Recruitment", m.recruitment), [""], ...block("Terminations", m.terminations)])
}

export function payCsv(p: EquityPay): string {
  return sheet([["Occupational level", "Group", "People", "Highest (R a year)", "Lowest (R a year)", "Mean (R a year)", "Median (R a year)"],
    ...p.groups.map(g => [g.label, g.column ? columnLabel(g.column) : "All in this level", g.count, g.highest, g.lowest, g.mean, g.median])])
}

export const movementFileName = (from: string, to: string) => `equity-movement-${from}-to-${to}.csv`
export const payFileName = (asOf: string) => `equity-pay-${asOf}.csv`
export const money = (n: number) => `R ${Number(n).toLocaleString("en-ZA", { maximumFractionDigits: 0 })}`
