export type ReportKind = "profit-and-loss" | "balance-sheet" | "trial-balance"

/** The Balance Sheet and Trial Balance are positions as at a date; only the Profit and Loss covers a period. */
export function isAsAt(kind: ReportKind): boolean {
  return kind !== "profit-and-loss"
}

export function fromLabel(kind: ReportKind): string {
  return isAsAt(kind) ? "Financial year starts" : "From"
}

export function toLabel(kind: ReportKind): string {
  return isAsAt(kind) ? "As at" : "To"
}

export function reportHint(kind: ReportKind): string | null {
  return isAsAt(kind)
    ? "Shows everything posted up to the 'as at' date. Profit from earlier years is shown in Retained Earnings; profit from the financial year start is Current Year Earnings."
    : null
}

export interface ExportLine { accountCode: string; accountName: string; amount: number; grossDebit?: number; grossCredit?: number }
export interface ExportReport { fromDate: string; toDate: string; netResult: number; sections: { title: string; lines: ExportLine[]; total: number }[] }

export const REPORT_TITLE: Record<ReportKind, string> = {
  "profit-and-loss": "Profit and Loss",
  "balance-sheet": "Balance Sheet",
  "trial-balance": "Trial Balance",
}

const NET_LABEL: Record<ReportKind, string> = {
  "profit-and-loss": "Net profit",
  "balance-sheet": "Liabilities + Equity",
  "trial-balance": "Net difference",
}

/** The rows of a CSV copy of a report: a heading, then every section's lines and total, then the bottom line. */
export function reportCsvRows(kind: ReportKind, report: ExportReport): (string | number | null)[][] {
  const withGross = report.sections.some(s => s.lines.some(l => l.grossDebit !== undefined || l.grossCredit !== undefined))
  const rows: (string | number | null)[][] = [
    [REPORT_TITLE[kind]],
    [isAsAt(kind) ? "As at" : "Period", isAsAt(kind) ? report.toDate : `${report.fromDate} to ${report.toDate}`],
    [],
    withGross ? ["Section", "Code", "Account", "Amount", "Debit", "Credit"] : ["Section", "Code", "Account", "Amount"],
  ]
  for (const s of report.sections) {
    for (const l of s.lines) {
      const base: (string | number | null)[] = [s.title, l.accountCode, l.accountName, l.amount]
      rows.push(withGross ? [...base, l.grossDebit ?? null, l.grossCredit ?? null] : base)
    }
    const total: (string | number | null)[] = [`Total ${s.title}`, "", "", s.total]
    rows.push(withGross ? [...total, null, null] : total)
  }
  rows.push([], [NET_LABEL[kind], "", "", report.netResult])
  return rows
}

/** A file name for an exported report, without the extension. */
export function reportFileBase(kind: ReportKind, from: string, to: string): string {
  return isAsAt(kind) ? `${kind}-as-at-${to}` : `${kind}-${from}-to-${to}`
}

export type CompareWith = "" | "PRIOR_PERIOD" | "PRIOR_YEAR"

export const COMPARE_LABEL: Record<Exclude<CompareWith, "">, string> = {
  PRIOR_PERIOD: "Previous period",
  PRIOR_YEAR: "Same period last year",
}

export interface CompareRow { section: string; accountCode: string; accountName: string; current: number; previous: number; change: number; percent: number | null }
export interface CompareSection { title: string; rows: CompareRow[]; current: number; previous: number; change: number; percent: number | null }

/** Percentage change on the earlier figure; none when there was nothing before (a percentage of zero means nothing). */
export function percentChange(current: number, previous: number): number | null {
  if (!previous) return null
  return Math.round(((current - previous) / Math.abs(previous)) * 1000) / 10
}

/**
 * The two reports lined up by account code, section by section, in the current report's order. An account that had no
 * activity in one of the periods shows 0 there; an account only in the earlier period is added after the current ones.
 */
export function compareSections(current: ExportReport, previous: ExportReport): { sections: CompareSection[]; currentNet: number; previousNet: number; netChange: number; netPercent: number | null } {
  const titles = [...new Set([...current.sections.map(s => s.title), ...previous.sections.map(s => s.title)])]
  const sections = titles.map(title => {
    const cs = current.sections.find(s => s.title === title)
    const ps = previous.sections.find(s => s.title === title)
    const rows = new Map<string, CompareRow>()
    for (const l of cs?.lines ?? []) rows.set(l.accountCode, { section: title, accountCode: l.accountCode, accountName: l.accountName, current: l.amount, previous: 0, change: 0, percent: null })
    for (const l of ps?.lines ?? []) {
      const r = rows.get(l.accountCode) ?? { section: title, accountCode: l.accountCode, accountName: l.accountName, current: 0, previous: 0, change: 0, percent: null }
      r.previous = l.amount
      rows.set(l.accountCode, r)
    }
    const list = [...rows.values()].map(r => ({ ...r, change: round2(r.current - r.previous), percent: percentChange(r.current, r.previous) }))
    const c = cs?.total ?? 0, p = ps?.total ?? 0
    return { title, rows: list, current: c, previous: p, change: round2(c - p), percent: percentChange(c, p) }
  })
  return { sections, currentNet: current.netResult, previousNet: previous.netResult, netChange: round2(current.netResult - previous.netResult), netPercent: percentChange(current.netResult, previous.netResult) }
}

function round2(n: number): number { return Math.round(n * 100) / 100 }

export function comparativeCsvRows(compare: Exclude<CompareWith, "">, current: ExportReport, previous: ExportReport): (string | number | null)[][] {
  const c = compareSections(current, previous)
  const rows: (string | number | null)[][] = [
    ["Profit and Loss", COMPARE_LABEL[compare]],
    ["Current period", `${current.fromDate} to ${current.toDate}`],
    ["Compared with", `${previous.fromDate} to ${previous.toDate}`],
    [],
    ["Section", "Code", "Account", "Current", "Previous", "Change", "Change %"],
  ]
  for (const s of c.sections) {
    for (const r of s.rows) rows.push([s.title, r.accountCode, r.accountName, r.current, r.previous, r.change, r.percent])
    rows.push([`Total ${s.title}`, "", "", s.current, s.previous, s.change, s.percent])
  }
  rows.push([], ["Net profit", "", "", c.currentNet, c.previousNet, c.netChange, c.netPercent])
  return rows
}
