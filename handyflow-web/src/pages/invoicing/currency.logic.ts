// Foreign currency on a quote or invoice. The document is stored and booked in rand; the foreign prices and the rate are kept beside it.
export interface CurrencyList { supported: string[]; lastRates: Record<string, number> }
export interface CurrencyView {
  currency: string; rate: number
  foreignSubtotal: number; foreignVat: number; foreignTotal: number
  lines: { id: string; foreignUnitPrice: number; foreignLineTotal: number }[]
}

export const MAX_RATE = 1_000_000

export function readCurrencies(d: unknown): CurrencyList {
  const o = (d && typeof d === "object" ? d : {}) as Record<string, unknown>
  const supported = Array.isArray(o.supported) ? o.supported.filter((c): c is string => typeof c === "string") : []
  const lastRates: Record<string, number> = {}
  if (o.lastRates && typeof o.lastRates === "object")
    for (const [k, v] of Object.entries(o.lastRates as Record<string, unknown>)) if (typeof v === "number" && v > 0) lastRates[k] = v
  return { supported, lastRates }
}

/** The foreign view of a saved document; null for a rand document or anything unreadable. */
export function readView(d: unknown): CurrencyView | null {
  if (!d || typeof d !== "object") return null
  const o = d as Record<string, unknown>
  if (typeof o.currency !== "string" || !o.currency || typeof o.rate !== "number") return null
  const num = (v: unknown) => (typeof v === "number" ? v : 0)
  const lines = Array.isArray(o.lines)
    ? o.lines.filter((l): l is Record<string, unknown> => !!l && typeof l === "object")
        .map(l => ({ id: String(l.id ?? ""), foreignUnitPrice: num(l.foreignUnitPrice), foreignLineTotal: num(l.foreignLineTotal) }))
    : []
  return { currency: o.currency, rate: o.rate, foreignSubtotal: num(o.foreignSubtotal), foreignVat: num(o.foreignVat), foreignTotal: num(o.foreignTotal), lines }
}

/** The rate as a number: positive, at most six decimals; null otherwise. */
export function rateOfText(text: string | undefined): number | null {
  const t = (text ?? "").trim()
  if (!/^\d+(\.\d{1,6})?$/.test(t)) return null
  const n = Number(t)
  return n > 0 && n <= MAX_RATE ? n : null
}

/** Why the currency and rate cannot be used, or null. An empty currency is rand. */
export function currencyError(currency: string | undefined, rate: string | undefined): string | null {
  if (!currency) return null
  return rateOfText(rate) == null ? `Enter the exchange rate: how many rand one ${currency} is worth, for example 18.50.` : null
}

/** USD 1 234.50, written the way the server prints it on the PDF. */
export function moneyIn(code: string | undefined, n: number): string {
  const body = Math.abs(n).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })
  return `${n < 0 ? "−" : ""}${code || "R"} ${body}`
}

/** The rand equivalent of a foreign amount, rounded to the cent. */
export const randOf = (foreign: number, rate: number) => Math.round(foreign * rate * 100) / 100

/** The rate to suggest for a currency: the last one used, else empty. */
export const suggestedRate = (list: CurrencyList | undefined, code: string): string => {
  const r = list?.lastRates?.[code]
  return r ? String(r) : ""
}
