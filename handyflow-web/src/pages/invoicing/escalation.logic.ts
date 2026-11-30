// src/pages/invoicing/escalation.logic.ts
//
// The yearly price increase on a recurring schedule: checking what was typed (the same limits the server holds),
// and showing what each invoice will cost after the increase. The server does the real work on the day.
import type { LineItem } from "./billing.logic"

export interface EscalationHistoryRow { appliedOn: string; percent: number; totalBefore: number; totalAfter: number }

export const round2 = (n: number) => Math.round((n + Number.EPSILON) * 100) / 100

/** Today in South Africa as yyyy-mm-dd, because that is the business day the server uses. */
export function todaySA(now: Date = new Date()): string {
  return new Intl.DateTimeFormat("en-CA", { timeZone: "Africa/Johannesburg", year: "numeric", month: "2-digit", day: "2-digit" }).format(now)
}

export function plusYears(iso: string, years: number): string {
  const [y, m, d] = iso.split("-").map(Number)
  const dt = new Date(Date.UTC(y + years, m - 1, d))
  if (dt.getUTCMonth() !== m - 1) dt.setUTCDate(0) // 29 Feb into a non-leap year
  return dt.toISOString().slice(0, 10)
}

/** The message to show, or "" when what was typed can be saved. Both blank means "turn it off". */
export function escalationError(percent: string, firstOn: string, today: string): string {
  const p = percent.trim()
  if (!p && !firstOn) return ""
  if (!p) return "Enter the percentage, or clear the date to turn the yearly increase off."
  if (!firstOn) return "Choose the date of the first increase."
  if (!/^\d+(\.\d{1,2})?$/.test(p)) return "Enter the percentage as a number with at most two decimals, for example 7.5."
  const n = Number(p)
  if (n <= 0) return "The increase must be more than 0%."
  if (n > 100) return "The increase can be at most 100%."
  if (firstOn <= today) return "The first increase must be on a future date."
  if (firstOn > plusYears(today, 5)) return "The first increase can be at most 5 years away."
  return ""
}

export interface Preview { subtotal: number; vat: number; total: number }

/** What one invoice comes to at these prices, rounding each line to the cent the way the invoice does. */
export function totalsAt(lines: LineItem[], percent = 0): Preview {
  let subtotal = 0, vat = 0
  for (const l of lines) {
    const price = round2(Number(l.unitPrice) * (1 + percent / 100))
    const net = round2(Number(l.quantity) * price)
    subtotal += net
    vat += round2(net * (Number(l.vatRate ?? 15) / 100))
  }
  subtotal = round2(subtotal); vat = round2(vat)
  return { subtotal, vat, total: round2(subtotal + vat) }
}

export function toPayload(percent: string, firstOn: string): { percent: number | null; firstOn: string | null } {
  return percent.trim() ? { percent: Number(percent), firstOn } : { percent: null, firstOn: null }
}
