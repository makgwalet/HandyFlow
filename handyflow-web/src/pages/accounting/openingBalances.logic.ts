/** Opening balances and the financial year (audit finding 1.5). The server checks everything again; this keeps the screen honest. */

export const MONTH_NAMES = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]

const pad = (n: number) => String(n).padStart(2, "0")

/** The first day (yyyy-mm-dd) of the financial year that {@code today} falls in, when the year starts in {@code startMonth} (1-12). */
export function financialYearStart(today: Date, startMonth: number): string {
  const month = startMonth >= 1 && startMonth <= 12 ? startMonth : 1
  const year = today.getMonth() + 1 >= month ? today.getFullYear() : today.getFullYear() - 1
  return `${year}-${pad(month)}-01`
}

export interface TakeOnLine { accountId: string; debit: string; credit: string }

const cents = (v: string): number => {
  const n = Number(v.replace(/\s/g, "").replace(",", "."))
  return Number.isFinite(n) ? Math.round(n * 100) : NaN
}

export function lineAmounts(l: TakeOnLine): { debit: number; credit: number } {
  return { debit: l.debit.trim() === "" ? 0 : cents(l.debit), credit: l.credit.trim() === "" ? 0 : cents(l.credit) }
}

/** Totals in rands of the lines that have an amount, and how far apart they are. */
export function takeOnTotals(lines: TakeOnLine[]): { debits: number; credits: number; difference: number } {
  let d = 0, c = 0
  for (const l of lines) {
    const a = lineAmounts(l)
    if (Number.isFinite(a.debit)) d += a.debit
    if (Number.isFinite(a.credit)) c += a.credit
  }
  return { debits: d / 100, credits: c / 100, difference: Math.abs(d - c) / 100 }
}

/** What stops the opening balances being loaded, or null when they can go. Only lines with an amount count. */
export function takeOnProblem(goLive: string, today: string, lines: TakeOnLine[]): string | null {
  if (!goLive) return "Choose the go-live date"
  if (goLive > today) return "The go-live date cannot be in the future"
  const used = lines.filter(l => l.debit.trim() !== "" || l.credit.trim() !== "" || l.accountId !== "")
  if (used.length === 0) return "Enter at least one opening balance"
  const seen = new Set<string>()
  for (const [i, l] of used.entries()) {
    const n = i + 1
    if (!l.accountId) return `Line ${n} has no account`
    if (seen.has(l.accountId)) return `Line ${n} repeats an account. Use one line per account`
    seen.add(l.accountId)
    const a = lineAmounts(l)
    if (Number.isNaN(a.debit) || Number.isNaN(a.credit)) return `Line ${n} has an amount that is not a number`
    if (a.debit < 0 || a.credit < 0) return `Line ${n} is negative. Put it on the other side instead`
    if (a.debit > 0 && a.credit > 0) return `Line ${n} has both a debit and a credit`
    if (a.debit === 0 && a.credit === 0) return `Line ${n} has no amount`
  }
  const t = takeOnTotals(used)
  if (t.difference !== 0) return `Out of balance by R ${t.difference.toFixed(2)}`
  return null
}
