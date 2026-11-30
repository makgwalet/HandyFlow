// src/pages/invoicing/retainerOverage.logic.ts
//
// Billing the hours a retainer's client used beyond the committed hours.
export interface OverageInvoice { invoiceId: string; invoiceNumber: string; status: string; hours: number; total: number }
export interface OverageView {
  retainerId: string; committed: number; consumed: number; billed: number; unbilled: number; ratePerHour: number | null
  amountExVat: number; problem: string | null; invoices: OverageInvoice[]
}

export const isOverageView = (x: unknown): x is OverageView => {
  const v = x as OverageView | null
  return !!v && typeof v.retainerId === "string" && typeof v.unbilled === "number" && Array.isArray(v.invoices)
}

/** Whether the panel has anything to say: hours waiting to be billed, or overage invoices already made. */
export const hasOverageToShow = (v: OverageView) => v.unbilled > 0 || v.invoices.length > 0

/** Hours as the person reads them: "5.5", "2", "0.25". */
export const hoursText = (h: number) => String(Math.round(h * 100) / 100)

/** The button's wording, or null when there is nothing to bill (or it cannot be done now). */
export function createLabel(v: OverageView): string | null {
  if (v.problem || v.unbilled <= 0) return null
  return `Create a draft for ${hoursText(v.unbilled)} extra hour${v.unbilled === 1 ? "" : "s"}`
}
