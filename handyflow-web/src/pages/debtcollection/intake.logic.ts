// Pure helpers for the intake screen: customers with overdue invoices and no case yet.

export interface IntakeRow { customerId: string; customerName: string; overdueCount: number; overdueOwed: number; oldestDaysOverdue: number; allOutstanding: number }
export interface Overview { rows: IntakeRow[]; totalCustomers: number; truncated: boolean; walkInInvoices: number; noDueDate: number }

export function filterProblem(minDays: string, minBalance: string): string | null {
  if (minDays.trim() === "" || !Number.isInteger(Number(minDays)) || Number(minDays) < 1) return "Days overdue must be a whole number, 1 or more."
  if (minBalance.trim() !== "" && !(Number(minBalance) >= 0)) return "The minimum amount cannot be negative."
  return null
}

export const daysLabel = (n: number) => `${n} day${n === 1 ? "" : "s"} overdue`

/** What opening the case will cover. The case takes every outstanding invoice of the customer, not only the overdue ones. */
export function coverNote(r: IntakeRow, fmt: (n: number) => string): string {
  return r.allOutstanding > r.overdueOwed + 0.004
    ? `The case will cover everything this customer owes (${fmt(r.allOutstanding)}), including invoices not yet overdue.`
    : `The case will cover ${fmt(r.allOutstanding)}.`
}

/** Notes for things that are left out of the list, so a short list is not mistaken for a clean book. */
export function leftOutNotes(o: Pick<Overview, "walkInInvoices" | "noDueDate" | "truncated" | "totalCustomers">, shown: number): string[] {
  const out: string[] = []
  if (o.truncated) out.push(`Showing the largest ${shown} of ${o.totalCustomers} customers.`)
  if (o.walkInInvoices > 0) out.push(`${o.walkInInvoices} outstanding invoice${o.walkInInvoices === 1 ? " has" : "s have"} no customer (walk-in), so no case can be opened from them here.`)
  if (o.noDueDate > 0) out.push(`${o.noDueDate} outstanding invoice${o.noDueDate === 1 ? " has" : "s have"} no due date and cannot be called overdue.`)
  return out
}
