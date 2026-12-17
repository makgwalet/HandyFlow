// Customer purchase history helpers (phase 3 C2). POS's own sales and refunds for one linked customer.

export interface HistoryRow {
  id: string; transactionNumber: string; createdAt: string; kind: "SALE" | "REFUND"; status: string
  totalAmount: number | string; paymentMethod: string; items: string
}
export interface History {
  customerId: string; salesCount: number; salesTotal: number | string; refundsCount: number; refundsTotal: number | string
  netTotal: number | string; lastPurchaseAt: string | null; rows: HistoryRow[]; totalRows: number; page: number; size: number
}

export function hasMore(h: Pick<History, "page" | "size" | "totalRows">): boolean {
  return (h.page + 1) * h.size < h.totalRows
}

/** A refund shows as money back: a minus sign in front of its total. */
export function signedTotal(r: Pick<HistoryRow, "kind" | "totalAmount">): number {
  const n = Number(r.totalAmount)
  return r.kind === "REFUND" ? -Math.abs(n) : n
}

export function summaryLine(h: Pick<History, "salesCount" | "refundsCount">): string {
  const s = `${h.salesCount} sale${h.salesCount === 1 ? "" : "s"}`
  return h.refundsCount > 0 ? `${s}, ${h.refundsCount} refund${h.refundsCount === 1 ? "" : "s"}` : s
}
