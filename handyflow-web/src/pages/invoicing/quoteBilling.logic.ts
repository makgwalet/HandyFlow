// src/pages/invoicing/quoteBilling.logic.ts
//
// Invoicing a quote in parts: a deposit now, the balance later. Checks what was typed (the same limits as the server)
// and shows roughly what the invoice will come to. The server works out the real lines.
import { round2 } from "./escalation.logic"

export interface QuoteBillingPart { invoiceId: string; invoiceNumber: string; percent: number; total: number; status: string }
export interface QuoteBilling { billedPercent: number; remainingPercent: number; invoices: QuoteBillingPart[] }

/** Anything unexpected from the server means "nothing invoiced in parts yet". */
export function readBilling(raw: unknown): QuoteBilling {
  const r = raw as Partial<QuoteBilling> | null
  const invoices = Array.isArray(r?.invoices) ? r!.invoices!.filter(p => p && typeof p.invoiceId === "string") : []
  const billed = Number(r?.billedPercent)
  if (!Number.isFinite(billed) || !Array.isArray(r?.invoices)) return { billedPercent: 0, remainingPercent: 100, invoices: [] }
  return { billedPercent: billed, remainingPercent: Math.max(0, round2(100 - billed)), invoices }
}

export const percentError = (percent: string, remaining: number): string => {
  const p = percent.trim()
  if (!p) return "Enter the percentage to invoice."
  if (!/^\d+(\.\d{1,2})?$/.test(p)) return "Enter the percentage as a number with at most two decimals, for example 30."
  const n = Number(p)
  if (n <= 0) return "The percentage must be more than 0."
  if (n > remaining) return `Only ${remaining}% of this quote is left to invoice.`
  return ""
}

/** About what an invoice for this part comes to, including VAT. */
export const partTotal = (quoteTotal: number, percent: number) => round2((Number(quoteTotal) * percent) / 100)

export const isFullyInvoiced = (b: QuoteBilling) => b.billedPercent >= 100
/** True once part, but not all, of the quote has been invoiced. */
export const isPartlyInvoiced = (b: QuoteBilling) => b.billedPercent > 0 && b.billedPercent < 100
