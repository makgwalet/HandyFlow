// Pure helpers for the creditor statement in the client portal.

export interface StatementLine {
  id: string; date: string; type: string; description: string; reference: string | null
  accountReference: string | null; signedAmount: number; balanceAfter: number
}
export interface Statement {
  from: string; to: string; openingBalance: number; received: number; reversed: number
  paidToClient: number; closingBalance: number; lines: StatementLine[]
}

export const fmtMoney = (n: number) => new Intl.NumberFormat("en-ZA", { style: "currency", currency: "ZAR" }).format(n ?? 0)

export function isoDay(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`
}

/** First day of the month and today, as the default period. */
export function defaultPeriod(now: Date = new Date()): { from: string; to: string } {
  return { from: isoDay(new Date(now.getFullYear(), now.getMonth(), 1)), to: isoDay(now) }
}

/** The whole of the previous calendar month. */
export function previousMonth(now: Date = new Date()): { from: string; to: string } {
  return { from: isoDay(new Date(now.getFullYear(), now.getMonth() - 1, 1)), to: isoDay(new Date(now.getFullYear(), now.getMonth(), 0)) }
}

export function periodProblem(from: string, to: string): string | null {
  if (!from || !to) return "Choose the first and last day."
  if (to < from) return "The last day cannot be before the first day."
  return null
}

/** True when opening plus movements equals closing, so a statement that does not add up is never shown as correct. */
export function adds(s: Statement): boolean {
  const cents = (n: number) => Math.round(n * 100)
  return cents(s.openingBalance) + cents(s.received) - cents(s.reversed) - cents(s.paidToClient) === cents(s.closingBalance)
}

export function lineLabel(type: string): string {
  return type === "RECEIPT" ? "Payment received" : type === "REVERSAL" ? "Payment reversed" : type === "REFUND" ? "Paid back to the debtor" : "Paid to you, after commission"
}
