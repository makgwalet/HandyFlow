import type { PaymentRow, PaymentState } from "../../types/payPayments.types"

export const STATE_LABEL: Record<PaymentState, string> = { NO_FILE: "No bank file", MADE: "File made", SENT: "Sent to bank", PAID: "Paid" }

export type PaymentFilter = "attention" | "all"

export function filterPayments(rows: PaymentRow[], filter: PaymentFilter): PaymentRow[] {
  return filter === "all" ? rows : rows.filter(r => r.state !== "PAID" || r.openReturns > 0)
}

/** Rows grouped by pay day, soonest first, for the "paid on the same day" view. */
export function groupByPayDate(rows: PaymentRow[]): { payDate: string; rows: PaymentRow[]; total: number }[] {
  const map = new Map<string, PaymentRow[]>()
  for (const r of rows) map.set(r.payDate, [...(map.get(r.payDate) ?? []), r])
  return [...map].sort((a, b) => a[0].localeCompare(b[0]))
    .map(([payDate, rs]) => ({ payDate, rows: rs, total: rs.reduce((t, r) => t + Number(r.fileTotal ?? r.totalNet ?? 0), 0) }))
}

export function referenceProblem(ref: string): string | null {
  const t = ref.trim()
  return t.length < 3 ? "Enter the bank's reference." : t.length > 60 ? "The reference is at most 60 characters." : null
}
