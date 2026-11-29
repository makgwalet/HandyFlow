/** Receivables and payables aging share one screen (audit section 3: "AR only. The menu says AR / AP"). */

export type AgingKind = "AR" | "AP"

export interface RawAgingLine {
  invoiceId?: string; invoiceNumber?: string; customerName?: string | null
  billId?: string; billNumber?: string; supplierName?: string | null
  dueDate: string | null; daysOverdue: number; balance: number; bucket: string
}
export interface RawAgingReport {
  asAt: string; lines: RawAgingLine[]
  current: number; days1to30: number; days31to60: number; days61to90: number; over90: number; total: number
}
export interface AgingRow { id: string; reference: string; party: string; dueDate: string | null; daysOverdue: number; balance: number; bucket: string }

export const AGING_ENDPOINT: Record<AgingKind, string> = {
  AR: "/api/v1/accounting/reports/ar-aging",
  AP: "/api/v1/ap/aging",
}

export const AGING_WORDS: Record<AgingKind, { title: string; document: string; documents: string; party: string; total: string; empty: string; fallbackParty: string }> = {
  AR: { title: "AR Aging Report", document: "invoice", documents: "invoices", party: "Customer", total: "Total Outstanding AR",
        empty: "All invoices are either paid, cancelled, or not yet issued.", fallbackParty: "Walk-in client" },
  AP: { title: "AP Aging Report", document: "bill", documents: "bills", party: "Supplier", total: "Total Outstanding AP",
        empty: "All bills are either paid, cancelled, or not yet approved.", fallbackParty: "Unknown supplier" },
}

export function agingRows(kind: AgingKind, report: RawAgingReport | undefined): AgingRow[] {
  return (report?.lines ?? []).map((l, i) => kind === "AR"
    ? { id: l.invoiceId ?? `ar-${i}`, reference: l.invoiceNumber ?? "", party: l.customerName ?? AGING_WORDS.AR.fallbackParty,
        dueDate: l.dueDate, daysOverdue: l.daysOverdue, balance: l.balance, bucket: l.bucket }
    : { id: l.billId ?? `ap-${i}`, reference: l.billNumber ?? "", party: l.supplierName ?? AGING_WORDS.AP.fallbackParty,
        dueDate: l.dueDate, daysOverdue: l.daysOverdue, balance: l.balance, bucket: l.bucket })
}

/** The header and rows for a CSV of the aging, with a total at the bottom. */
export function agingCsv(kind: AgingKind, report: RawAgingReport | undefined): (string | number | null)[][] {
  const w = AGING_WORDS[kind]
  const rows = agingRows(kind, report)
  return [
    [w.title, report?.asAt ?? ""],
    [kind === "AR" ? "Invoice" : "Bill", w.party, "Due date", "Days overdue", "Balance", "Bucket"],
    ...rows.map(r => [r.reference, r.party, r.dueDate, r.daysOverdue, r.balance, r.bucket]),
    ["Total", "", "", "", report?.total ?? 0, ""],
  ]
}

/** What to tell the person when the payables aging could not be loaded. */
export function agingErrorMessage(kind: AgingKind, status: number | undefined): string {
  if (kind === "AP" && status === 403) return "Payables aging needs access to Accounts Payable. Ask an administrator to give you AP read access."
  return `Failed to load the ${kind === "AR" ? "receivables" : "payables"} aging report`
}
