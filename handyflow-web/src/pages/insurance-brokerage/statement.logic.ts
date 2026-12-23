// The adviser statement: one adviser's share of the income recorded in a month, by policy. It only adds up amounts already recorded. It is not a payslip or a
// payout, and clawbacks sit beside commission and are not taken off it. The server decides who may open whose statement; this is wording, the CSV, and checks.
import { toCsv, type Cell } from "../hr/reports.logic"

export const KINDS = [
  ["INSURER_COMMISSION", "Insurer commission"],
  ["CLIENT_COMMISSION_PAID", "Commission paid by clients"],
  ["FEE_PAID", "Fees paid"],
  ["CLAWBACK", "Clawbacks"],
] as const

export interface StatementLine { policyId: string | null; policyNumber: string | null; insurer: string | null; client?: string | null; amounts: Record<string, number> }
export interface Statement { month: string; from: string; to: string; adviserUserId: string; adviserName: string; lines: StatementLine[]; totals: Record<string, number> }

export const STATEMENT_NOTE = "This adds up what has been recorded for the month, using each policy's adviser split. It is not a payslip or a payment, nothing is posted, and clawbacks are shown beside commission, not taken off it."

export function monthProblem(month: string): string | null {
  if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(month)) return "Choose a month"
  const y = Number(month.slice(0, 4))
  return y < 2000 || y > 2100 ? "Choose a month between 2000 and 2100" : null
}

/** The month before the one that today falls in, as 2026-11: the latest month that is complete. */
export function lastCompleteMonth(todayIso: string): string {
  const y = Number(todayIso.slice(0, 4)), m = Number(todayIso.slice(5, 7))
  const py = m === 1 ? y - 1 : y, pm = m === 1 ? 12 : m - 1
  return `${String(py).padStart(4, "0")}-${String(pm).padStart(2, "0")}`
}

/** What to call a line: the policy number, or a note when the income is not tied to a policy. */
export function lineLabel(l: StatementLine): string { return l.policyNumber || (l.policyId ? "Policy" : "Not tied to a policy") }

export function statementFileName(s: Statement): string { return `adviser-statement-${s.month}.csv` }

/** The statement as CSV rows. A client column appears only when the server sent client names (people who see every client). */
export function statementRows(s: Statement): Cell[][] {
  const withClient = s.lines.some(l => l.client !== undefined)
  const head: Cell[] = ["Policy", "Insurer", ...(withClient ? ["Client"] : []), ...KINDS.map(([, l]) => l)]
  const rows: Cell[][] = [
    ["Adviser statement", s.month], ["Adviser", s.adviserName], ["From", s.from], ["To", s.to], [], head,
    ...s.lines.map(l => [lineLabel(l), l.insurer ?? "", ...(withClient ? [l.client ?? ""] : []), ...KINDS.map(([k]) => l.amounts[k] ?? 0)] as Cell[]),
    ["Total", "", ...(withClient ? [""] : []), ...KINDS.map(([k]) => s.totals[k] ?? 0)],
    [], [STATEMENT_NOTE],
  ]
  return rows
}

export function statementCsv(s: Statement): string { return toCsv(statementRows(s)) }
