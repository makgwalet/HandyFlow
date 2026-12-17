// A4: sales on account that have no finished invoice, and what a manager can do about each. POS keeps the link, never a balance.

export interface AccountInvoiceRow {
  saleId: string; transactionNumber: string; soldAt: string | null; customerId: string | null; customerName: string | null
  total: number | string; state: string | null; invoiceNumber: string | null; note: string | null
}

/** Plain words for where a sale's invoice stands. A missing state means no attempt was made. */
export function stateText(state: string | null): string {
  switch (state) {
    case null: case undefined: case "NONE": return "No invoice made"
    case "CLAIMED": return "Being made"
    case "FAILED": return "Failed, can be retried"
    case "NOT_LINKED": return "Made but not linked"
    case "CREATED": return "Draft invoice made"
    default: return state
  }
}

/** A retry is offered for every state except one where an invoice already exists: making a second would bill twice. */
export function canRetry(row: Pick<AccountInvoiceRow, "state" | "customerId">): boolean {
  if (!row.customerId) return false
  return row.state !== "NOT_LINKED" && row.state !== "CREATED"
}

/** What to tell the manager when a retry is not offered or needs care. Null when nothing needs saying. */
export function rowNote(row: Pick<AccountInvoiceRow, "state" | "customerId" | "invoiceNumber" | "note">): string | null {
  if (row.state === "NOT_LINKED") return `Invoice ${row.invoiceNumber ?? ""} was made in Invoicing but not linked here. Find it there. Do not make another.`.replace("  ", " ")
  if (!row.customerId) return "This sale has no customer, so no invoice can be made here. Raise it in Invoicing."
  return row.note
}

export interface AccountInvoiceStatus {
  saleId: string; transactionNumber: string; state: string | null; invoiceNumber: string | null; invoiceStatus: string | null
  invoiceTotal: number | string | null; paid: number | string | null; credited: number | string | null; owing: number | string | null; note: string | null
}

/** Plain words for an invoice's own status in Invoicing. Unknown words are shown as they are. */
export function invoiceStatusText(status: string | null): string {
  switch (status) {
    case "DRAFT": return "Draft (not sent to the customer)"
    case "ISSUED": case "SENT": return "Issued"
    case "PARTIALLY_PAID": return "Part paid"
    case "PAID": return "Paid"
    case "VOID": case "CANCELLED": return "Cancelled"
    case null: case undefined: return ""
    default: return status
  }
}

/** One line a manager can read: the invoice, its status, and what is owed when Invoicing was read. */
export function statusSummary(s: AccountInvoiceStatus, money: (n: number) => string): string {
  if (s.note && s.invoiceStatus == null) return s.invoiceNumber ? `Invoice ${s.invoiceNumber}. ${s.note}` : s.note
  if (s.invoiceStatus == null) return stateText(s.state)
  const owing = s.owing == null ? "" : Number(s.owing) > 0 ? ` · ${money(Number(s.owing))} still owed` : " · nothing owed"
  return `Invoice ${s.invoiceNumber ?? ""} · ${invoiceStatusText(s.invoiceStatus)}${owing}`.replace("Invoice  ·", "Invoice ·")
}
