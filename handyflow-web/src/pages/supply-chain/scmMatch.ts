// SC-4: wording and grouping for invoice match problems. Pure.

export interface MatchException {
  id: string; type: string; resultingStatus?: string; message: string
  expectedValue?: number | null; actualValue?: number | null; status: string; createdAt?: string; resolvedAt?: string | null
}

const LABELS: Record<string, string> = {
  SUPPLIER_MISMATCH: "Different supplier from the order",
  PO_NOT_INVOICEABLE: "The order cannot be invoiced yet",
  LINE_NOT_ON_PO: "A line is not on the order",
  PRICE_VARIANCE: "Price differs from the order",
  QUANTITY_VARIANCE: "Quantity differs",
  AMOUNT_VARIANCE: "Amount differs",
  TAX_VARIANCE: "VAT differs",
  TOTAL_MISMATCH: "Invoice total does not add up",
  POSSIBLE_DUPLICATE: "Possible duplicate invoice",
  MISSING_GRN: "Goods not received yet",
  UNMATCHED_LINE: "A line could not be matched",
  NO_PURCHASE_ORDER: "No purchase order",
  ENGINE_ERROR: "The match could not be completed",
}

export const exceptionLabel = (type: string) => LABELS[type] ?? type.toLowerCase().replace(/_/g, " ").replace(/^./, (c) => c.toUpperCase())

/** Open problems first; resolved ones are only counted. */
export function splitExceptions(all: MatchException[]) {
  const isOpen = (x: MatchException) => !x.resolvedAt && x.status !== "RESOLVED"
  return { open: all.filter(isOpen), resolved: all.filter((x) => !isOpen(x)) }
}

/** Matching can only be run again while the invoice is still being checked or is disputed. */
export const canRematch = (invoiceStatus: string) => ["RECEIVED", "UNDER_REVIEW", "DISPUTED"].includes(invoiceStatus)
