import { currencyError, rateOfText, type CurrencyView } from "./currency.logic"
// src/pages/invoicing/document.logic.ts
//
// Pure rules for writing a quote or an invoice: what a line and the document add up to, which VAT a line can carry, what must be
// filled in, and the body that is sent to the server. The arithmetic is done in whole cents and mirrors the server
// (DocumentRules.java) so the total on screen is the total on the PDF: each line is rounded half up to the cent, the VAT on each line is
// rounded half up, and the document is the sum of its rounded lines. The same golden figures are tested on both sides.

export type DocumentKind = "quote" | "invoice"
export type LineVat = "standard" | "zero"

export interface EditorLine {
  key: string
  catalogueItemId?: string
  description: string
  unit: string
  /** Typed text, so "1." and "" are possible while typing. */
  quantity: string
  unitPrice: string
  /** Percent off quantity x unit price, as typed. Empty means none. */
  discount?: string
  vat: LineVat
}

export interface VatTreatment { registered: boolean; ratePercent: number }
/** What to assume until the company's setting has loaded (the server decides in the end). */
export const DEFAULT_TREATMENT: VatTreatment = { registered: true, ratePercent: 15 }

export interface DocumentForm {
  clientType: "existing" | "walkin"
  customerId: string
  walkinName: string
  walkinEmail: string
  walkinPhone: string
  /** A walk-in customer's address, one line per row; invoices only. */
  walkinAddress: string
  title: string
  notes: string
  /** The customer's own reference (their purchase order number); invoices only. */
  customerReference: string
  /** The branch whose number series the new document uses; empty is the main series. */
  branchId?: string
  /** A foreign currency code (USD); empty is rand. When set, the unit prices on the lines are in that currency. */
  currency?: string
  /** Rand per one unit of the currency, as typed. */
  exchangeRate?: string
  lines: EditorLine[]
}

export const MAX_ADDRESS = 500
export const MAX_LINES = 200
export const MAX_DESCRIPTION = 500
export const MAX_UNIT = 50
export const MAX_TITLE = 255
export const MAX_REFERENCE = 100

const MONEY = /^\d+(\.\d{1,2})?$/

/** "33.33" -> 3333. Null for anything that is not a non-negative number with at most two decimals. */
export function toCents(text: string): number | null {
  const t = (text ?? "").trim()
  return MONEY.test(t) ? Math.round(Number(t) * 100) : null
}

/** Quantity x price in cents (both given in cents), rounded half up: the server's line total. */
export const lineCentsOf = (qtyCents: number, priceCents: number, discountPercent = 0) =>
  discountPercent === 0 ? Math.floor((qtyCents * priceCents + 50) / 100)
    : Math.floor((qtyCents * priceCents * (10000 - Math.round(discountPercent * 100)) + 500000) / 1000000)

/** The discount as a number of percent, 0 when empty, or null when it is not a number from 0 to 100 with at most two decimals. */
export function discountOf(text: string | undefined): number | null {
  const t = (text ?? "").trim()
  if (t === "") return 0
  if (!/^\d{1,3}(\.\d{1,2})?$/.test(t)) return null
  const n = Number(t)
  return n >= 0 && n <= 100 ? n : null
}
/** VAT on a line total (cents) at a rate in percent with up to two decimals, rounded half up. */
export const vatCentsOf = (lineCents: number, ratePercent: number) => Math.floor((lineCents * Math.round(ratePercent * 100) + 5000) / 10000)

/** The percent a line is charged at under the company's VAT treatment. */
export const rateOf = (line: Pick<EditorLine, "vat">, t: VatTreatment) => (!t.registered || line.vat === "zero" ? 0 : t.ratePercent)

export interface Totals { subtotal: number; vat: number; total: number }

/** Document totals in rand. A line that cannot be read yet counts as nothing. */
export function documentTotals(lines: Pick<EditorLine, "quantity" | "unitPrice" | "vat" | "discount">[], t: VatTreatment): Totals {
  let sub = 0, vat = 0
  for (const l of lines) {
    const q = toCents(l.quantity), p = toCents(l.unitPrice)
    const d = discountOf(l.discount)
    if (q == null || p == null || d == null) continue
    const lt = lineCentsOf(q, p, d)
    sub += lt
    vat += vatCentsOf(lt, rateOf(l, t))
  }
  return { subtotal: sub / 100, vat: vat / 100, total: (sub + vat) / 100 }
}

/** One line's total in rand, or null while it cannot be read. */
export function lineTotalOf(l: Pick<EditorLine, "quantity" | "unitPrice" | "discount">): number | null {
  const q = toCents(l.quantity), p = toCents(l.unitPrice), d = discountOf(l.discount)
  return q == null || p == null || d == null ? null : lineCentsOf(q, p, d) / 100
}

export function lineError(l: EditorLine, index: number): string | null {
  const n = index + 1
  if (!l.description.trim()) return `Line ${n} needs a description`
  if (l.description.trim().length > MAX_DESCRIPTION) return `Line ${n} has a description longer than ${MAX_DESCRIPTION} characters`
  if (!l.unit.trim()) return `Line ${n} needs a unit (for example Each or Hours)`
  if (l.unit.trim().length > MAX_UNIT) return `Line ${n} has a unit longer than ${MAX_UNIT} characters`
  const q = toCents(l.quantity)
  if (q == null) return `Line ${n} needs a quantity with at most two decimal places`
  if (q <= 0) return `Line ${n} needs a quantity above zero`
  if (toCents(l.unitPrice) == null) return `Line ${n} needs a unit price of zero or more, with at most two decimal places`
  if (discountOf(l.discount) == null) return `Line ${n} needs a discount from 0 to 100 percent, with at most two decimal places`
  return null
}

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const PHONE = /^(\+|0)[\d\s-]{7,}$/

/** Field-by-field problems for the form, keyed by field; "lines" holds the first line problem. Empty when the form can be saved. */
export function formErrors(kind: DocumentKind, f: DocumentForm): Record<string, string> {
  const e: Record<string, string> = {}
  const noun = kind === "quote" ? "Quote" : "Invoice"
  if (f.clientType === "existing" && !f.customerId) e.customerId = "Please select a customer"
  if (f.clientType === "walkin") {
    if (!f.walkinName.trim()) e.walkinName = "Walk-in client name is required"
    if (f.walkinEmail.trim() && !EMAIL.test(f.walkinEmail.trim())) e.walkinEmail = "Please enter a valid email address"
    if (f.walkinPhone.trim() && !PHONE.test(f.walkinPhone.trim())) e.walkinPhone = "Phone must start with + or 0 and contain only numbers"
    if (kind === "invoice" && f.walkinAddress.trim().length > MAX_ADDRESS) e.walkinAddress = `The address can be at most ${MAX_ADDRESS} characters`
  }
  if (!f.title.trim()) e.title = `${noun} title is required`
  else if (f.title.trim().length > MAX_TITLE) e.title = `The title can be at most ${MAX_TITLE} characters`
  const cur = currencyError(f.currency, f.exchangeRate)
  if (cur) e.currency = cur
  if (f.customerReference.trim().length > MAX_REFERENCE) e.customerReference = `The reference can be at most ${MAX_REFERENCE} characters`
  if (f.lines.length === 0) e.lines = "Add at least one line item"
  else if (f.lines.length > MAX_LINES) e.lines = `A document can have at most ${MAX_LINES} lines`
  else {
    for (let i = 0; i < f.lines.length; i++) {
      const p = lineError(f.lines[i], i)
      if (p) { e.lines = p; break }
    }
  }
  return e
}

/** The body for POST (create) and PUT (replace a draft). The rate sent is the one the screen showed; the server has the last word. */
export function toPayload(f: DocumentForm, t: VatTreatment, kind: DocumentKind = "invoice") {
  const walkin = f.clientType === "walkin"
  return {
    customerId: walkin ? undefined : f.customerId,
    title: f.title.trim(),
    notes: f.notes.trim(),
    customerReference: f.customerReference.trim() || undefined,
    branchId: f.branchId || undefined,
    currency: f.currency || undefined,
    exchangeRate: f.currency ? rateOfText(f.exchangeRate) ?? undefined : undefined,
    walkinClientName: walkin ? f.walkinName.trim() : undefined,
    walkinClientEmail: walkin && f.walkinEmail.trim() ? f.walkinEmail.trim() : undefined,
    walkinClientPhone: walkin && f.walkinPhone.trim() ? f.walkinPhone.trim() : undefined,
    walkinClientAddress: walkin && kind === "invoice" && f.walkinAddress.trim() ? f.walkinAddress.trim() : undefined,
    lines: f.lines.map(l => ({
      catalogueItemId: l.catalogueItemId,
      description: l.description.trim(),
      unit: l.unit.trim(),
      quantity: Number(l.quantity),
      unitPrice: Number(l.unitPrice),
      vatRate: rateOf(l, t),
      discountPercent: discountOf(l.discount) || undefined,
    })),
  }
}

export interface SavedDocument {
  customerId: string | null
  walkinClientName?: string | null; walkinClientEmail?: string | null; walkinClientPhone?: string | null; walkinClientAddress?: string | null
  title?: string | null; notes?: string | null; customerReference?: string | null
  lineItems?: { catalogueItemId?: string | null; description: string; unit?: string; quantity: number; unitPrice: number; vatRate?: number; discountPercent?: number }[]
}

let counter = 0
export const newLineKey = () => `l${Date.now().toString(36)}${(counter++).toString(36)}`

export const blankLine = (): EditorLine => ({ key: newLineKey(), description: "", unit: "Each", quantity: "1", unitPrice: "0", vat: "standard" })

export const emptyForm = (): DocumentForm => ({
  clientType: "existing", customerId: "", walkinName: "", walkinEmail: "", walkinPhone: "", walkinAddress: "", title: "", notes: "", customerReference: "", lines: [],
})

/** The editor's starting point for a saved draft. */
export function formFromDocument(d: SavedDocument, fx?: CurrencyView | null): DocumentForm {
  const walkin = !d.customerId
  return {
    currency: fx?.currency, exchangeRate: fx ? String(fx.rate) : undefined,
    clientType: walkin ? "walkin" : "existing",
    customerId: d.customerId ?? "",
    walkinName: d.walkinClientName ?? "", walkinEmail: d.walkinClientEmail ?? "", walkinPhone: d.walkinClientPhone ?? "", walkinAddress: d.walkinClientAddress ?? "",
    title: d.title ?? "", notes: d.notes ?? "", customerReference: d.customerReference ?? "",
    lines: (d.lineItems ?? []).map((li, i) => ({
      key: newLineKey(), catalogueItemId: li.catalogueItemId ?? undefined, description: li.description, unit: li.unit ?? "Each",
      quantity: String(li.quantity), unitPrice: String(fx?.lines[i]?.foreignUnitPrice ?? li.unitPrice), discount: Number(li.discountPercent ?? 0) > 0 ? String(li.discountPercent) : "", vat: Number(li.vatRate ?? 0) === 0 ? "zero" : "standard",
    })),
  }
}

/** The VAT choice for a line taken from the catalogue: its own zero rate is kept, anything else is the company's standard rate. */
export const vatForCatalogue = (catalogueRate: number | null | undefined): LineVat => (Number(catalogueRate ?? 15) === 0 ? "zero" : "standard")

/** Whether a quote or invoice can still be edited: only a draft. */
export const canEditDraft = (status: string) => status === "DRAFT"

/** Whether "Email invoice" is offered: issued invoices that are not cancelled (a draft is issued first). */
export const canEmailInvoice = (status: string) => status !== "DRAFT" && status !== "CANCELLED"
