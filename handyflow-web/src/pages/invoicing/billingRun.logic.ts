// Bulk billing run: one invoice per chosen customer from one template.
import { DEFAULT_TREATMENT, rateOf, toCents, type LineVat, type VatTreatment } from "./document.logic"

export const MAX_CUSTOMERS = 200
export const MAX_LINES = 50

export interface RunLine { key: string; description: string; unit: string; quantity: string; unitPrice: string; vat: LineVat }
export interface RunForm { title: string; notes: string; issue: boolean; customerIds: string[]; lines: RunLine[] }
export interface RunItem { customerId: string; customerName: string | null; invoiceId: string | null; status: string; error: string | null }
export interface RunResult { runId: string; repeated: boolean; requested: number; created: number; issued: number; held: number; failed: number; items: RunItem[] }

let n = 0
export const blankRunLine = (): RunLine => ({ key: `r${Date.now().toString(36)}${(n++).toString(36)}`, description: "", unit: "Each", quantity: "1", unitPrice: "0", vat: "standard" })

export function lineProblem(l: RunLine, i: number): string | null {
  const p = `Line ${i + 1}`
  if (!l.description.trim()) return `${p} needs a description.`
  if (!l.unit.trim()) return `${p} needs a unit.`
  const q = toCents(l.quantity)
  if (q == null || q <= 0) return `${p} needs a quantity above zero.`
  if (toCents(l.unitPrice) == null) return `${p} needs a price of zero or more.`
  return null
}

/** The first thing wrong with the form, or null. */
export function formProblem(f: RunForm): string | null {
  if (!f.title.trim()) return "Give the invoices a title."
  if (f.title.trim().length > 255) return "The title can be at most 255 characters."
  if (f.customerIds.length === 0) return "Choose at least one customer."
  if (f.customerIds.length > MAX_CUSTOMERS) return `A run can bill at most ${MAX_CUSTOMERS} customers.`
  if (f.lines.length === 0) return "Add at least one line."
  if (f.lines.length > MAX_LINES) return `A run can have at most ${MAX_LINES} lines.`
  for (let i = 0; i < f.lines.length; i++) { const p = lineProblem(f.lines[i], i); if (p) return p }
  return null
}

/** What the invoices will add up to for one customer, before VAT and with it, in rand. */
export function perInvoiceTotal(f: RunForm, t: VatTreatment = DEFAULT_TREATMENT): { subtotal: number; total: number } {
  let sub = 0, vat = 0
  for (const l of f.lines) {
    const q = toCents(l.quantity), p = toCents(l.unitPrice)
    if (q == null || p == null) continue
    const line = Math.floor((q * p + 50) / 100)
    sub += line
    vat += Math.floor((line * rateOf(l, t) + 50) / 100)
  }
  return { subtotal: sub / 100, total: (sub + vat) / 100 }
}

export function toBody(runKey: string, f: RunForm, t: VatTreatment = DEFAULT_TREATMENT) {
  return {
    runKey, title: f.title.trim(), notes: f.notes.trim() || undefined, issue: f.issue, customerIds: f.customerIds,
    lines: f.lines.map(l => ({ description: l.description.trim(), unit: l.unit.trim(), quantity: Number(l.quantity), unitPrice: Number(l.unitPrice), vatRate: rateOf(l, t) })),
  }
}

export const newRunKey = () => (globalThis.crypto && "randomUUID" in globalThis.crypto ? globalThis.crypto.randomUUID() :
  "xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx".replace(/[xy]/g, c => { const r = Math.floor(Math.random() * 16); return (c === "x" ? r : (r & 3) | 8).toString(16) }))

const num = (v: unknown) => (typeof v === "number" && Number.isFinite(v) ? v : 0)

export function readResult(d: unknown): RunResult | null {
  if (!d || typeof d !== "object") return null
  const o = d as Record<string, unknown>
  if (typeof o.runId !== "string") return null
  const items = Array.isArray(o.items) ? o.items.filter((i): i is Record<string, unknown> => !!i && typeof i === "object").map(i => ({
    customerId: String(i.customerId ?? ""), customerName: typeof i.customerName === "string" ? i.customerName : null,
    invoiceId: typeof i.invoiceId === "string" ? i.invoiceId : null, status: String(i.status ?? ""), error: typeof i.error === "string" ? i.error : null })) : []
  return { runId: o.runId, repeated: o.repeated === true, requested: num(o.requested), created: num(o.created), issued: num(o.issued), held: num(o.held), failed: num(o.failed), items }
}

export const STATUS_LABEL: Record<string, string> = { DRAFT: "Draft created", ISSUED: "Issued", HELD: "Waiting for approval", FAILED: "Not created" }

export function summary(r: RunResult): string {
  const parts = [`${r.created} invoice${r.created === 1 ? "" : "s"} created`]
  if (r.issued > 0) parts.push(`${r.issued} issued`)
  if (r.held > 0) parts.push(`${r.held} waiting for approval`)
  if (r.failed > 0) parts.push(`${r.failed} not created`)
  return (r.repeated ? "This run had already happened. " : "") + parts.join(", ") + "."
}
