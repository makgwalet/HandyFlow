// src/pages/warehousing/activityBillingLogic.ts
//
// Checks and wording for the activity billing screens (0950 to 0952 endpoints). They only save a round trip: the server decides.
// Money is compared in whole units of 1/10000 (prices allow 4 decimals) and quantities in thousandths, to avoid rounding drift.

export const RATED_EVENTS = ["RECEIPT", "PALLET_RECEIVED", "ORDER", "ORDER_LINE", "UNIT_PICKED", "CARTON_PACKED"] as const
export type RatedEvent = (typeof RATED_EVENTS)[number]

const EVENT_LABEL: Record<string, string> = {
  RECEIPT: "Per receipt (a fully received inbound shipment)", PALLET_RECEIVED: "Per pallet received (pallets recorded on a fully received shipment)", ORDER: "Per order shipped", ORDER_LINE: "Per order line picked",
  UNIT_PICKED: "Per unit picked", CARTON_PACKED: "Per carton packed", MANUAL: "Manual charge",
}
export const eventLabel = (e: string) => EVENT_LABEL[e] ?? e

export const MIN_TEXT = 5
export const MAX_DESCRIPTION = 200
export const MAX_NOTE = 300

function decimals(text: string): number { const i = text.indexOf("."); return i < 0 ? 0 : text.length - i - 1 }

/** A non-negative number with at most `max` decimals, or null. A comma counts as a decimal point. */
export function parseDecimal(text: string | undefined, max: number, allowZero: boolean): number | null {
  if (text == null) return null
  const t = text.trim().replace(",", ".")
  if (t === "" || !/^\d+(\.\d+)?$/.test(t)) return null
  if (decimals(t) > max) return null
  const n = Number(t)
  if (!Number.isFinite(n) || (!allowZero && n === 0)) return null
  return n
}

export const parsePrice = (t: string | undefined) => parseDecimal(t, 4, true)
export const parseQuantity = (t: string | undefined) => parseDecimal(t, 3, false)

export function ratedEventsWithoutPrice(inForce: string[]): string[] { return RATED_EVENTS.filter(e => !inForce.includes(e)) }

export function switchProblem(reason: string): string | null {
  return reason.trim().length < MIN_TEXT ? `Give a reason (at least ${MIN_TEXT} characters).` : null
}

export function rateProblem(eventType: string, price: string, from: string, today: string, note: string): string | null {
  if (!(RATED_EVENTS as readonly string[]).includes(eventType)) return "Choose what the price is for."
  if (parsePrice(price) == null) return "Enter a price of zero or more with at most 4 decimals."
  if (!from) return "Say when the price starts."
  if (from < today) return "A price cannot start in the past."
  if (note.trim().length > MAX_NOTE) return `The note can be at most ${MAX_NOTE} characters.`
  return null
}

export function chargeProblem(description: string, quantity: string, price: string, day: string, today: string): string | null {
  const d = description.trim().length
  if (d < MIN_TEXT) return `Describe the service (at least ${MIN_TEXT} characters).`
  if (d > MAX_DESCRIPTION) return `The description can be at most ${MAX_DESCRIPTION} characters.`
  if (parseQuantity(quantity) == null) return "Enter a quantity above zero with at most 3 decimals."
  if (parsePrice(price) == null) return "Enter a price of zero or more with at most 4 decimals."
  if (!day) return "Say which day the service was done."
  if (day > today) return "The service day cannot be in the future."
  return null
}

/** What a manual charge will come to, to two decimals, shown before it is saved (the server works it out for real). */
export function chargePreview(quantity: string, price: string): number | null {
  const q = parseQuantity(quantity); const p = parsePrice(price)
  if (q == null || p == null) return null
  return Math.round(((Math.round(q * 1000) * Math.round(p * 10000)) / 10_000_000) * 100) / 100
}

export interface PriceRow { id: string; eventType: string; unitPrice: number; effectiveFrom: string; note: string | null }

/** The price in force today for each event: the latest start on or before today. Later-dated prices are "coming". */
export function splitPrices(rates: PriceRow[], today: string): { inForce: PriceRow[]; coming: PriceRow[]; history: PriceRow[] } {
  const best = new Map<string, PriceRow>()
  for (const r of rates) if (r.effectiveFrom <= today) { const b = best.get(r.eventType); if (!b || r.effectiveFrom > b.effectiveFrom) best.set(r.eventType, r) }
  const inForce = RATED_EVENTS.flatMap(e => (best.has(e) ? [best.get(e) as PriceRow] : []))
  const ids = new Set(inForce.map(r => r.id))
  const coming = rates.filter(r => r.effectiveFrom > today).sort((a, b) => a.effectiveFrom.localeCompare(b.effectiveFrom))
  const history = rates.filter(r => r.effectiveFrom <= today && !ids.has(r.id)).sort((a, b) => b.effectiveFrom.localeCompare(a.effectiveFrom))
  return { inForce, coming, history }
}

export interface ChargeLine { amount: number; invoiceId: string | null }
export function chargeTotals(rows: ChargeLine[]): { billed: number; unbilled: number } {
  let billed = 0; let unbilled = 0
  for (const r of rows) { if (r.invoiceId) billed += Math.round(r.amount * 100); else unbilled += Math.round(r.amount * 100) }
  return { billed: billed / 100, unbilled: unbilled / 100 }
}
