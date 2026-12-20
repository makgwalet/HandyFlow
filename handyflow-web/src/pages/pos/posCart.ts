// Web till cart rules (POS-3b): custom items, held sales, split-payment legs. Pure, so each rule is tested without the page.

export interface CartLine {
  catalogueItemId: string          // "custom:<n>" for an item typed at the till
  itemName: string
  unitPrice: number
  qty: number
  discountPct: number
  taxClass?: string                // custom items only: STANDARD, ZERO_RATED or EXEMPT
}

export const CUSTOM_PREFIX = "custom:"
export const isCustom = (l: { catalogueItemId: string }) => l.catalogueItemId.startsWith(CUSTOM_PREFIX)

export const TAX_CLASSES: { value: string; label: string }[] = [
  { value: "STANDARD", label: "Standard rate" },
  { value: "ZERO_RATED", label: "Zero-rated" },
  { value: "EXEMPT", label: "Exempt" },
]

let customSeq = 0
/** A one-off item typed at the till. Null when the name or price is not usable. */
export function makeCustomItem(name: string, price: string, taxClass: string): CartLine | null {
  const n = name.trim()
  const p = Number(price)
  if (n.length < 2 || !Number.isFinite(p) || p <= 0) return null
  customSeq += 1
  return { catalogueItemId: `${CUSTOM_PREFIX}${Date.now().toString(36)}${customSeq}`, itemName: n.slice(0, 120), unitPrice: Math.round(p * 100) / 100, qty: 1, discountPct: 0, taxClass: taxClass || "STANDARD" }
}

/** The lines as the server wants them: a custom item has no catalogue id but carries its name and tax class. */
export function saleLines(cart: CartLine[]) {
  return cart.map((i) => ({
    catalogueItemId: isCustom(i) ? undefined : i.catalogueItemId,
    itemName: i.itemName,
    qty: i.qty,
    unitPrice: i.unitPrice,
    discountPct: i.discountPct,
    ...(isCustom(i) ? { taxClass: i.taxClass || "STANDARD" } : {}),
  }))
}

/** A sale discount typed as text: a number from 0 to 100, or 0 when empty. NaN means unusable. */
export function parseSaleDiscount(text: string): number {
  if (text.trim() === "") return 0
  const n = Number(text)
  return Number.isFinite(n) && n >= 0 && n <= 100 ? n : NaN
}

// ── Split payment ───────────────────────────────────────────────────────────

export interface Leg { method: string; amount: string; tendered: string; ref: string }
export const LEG_METHODS = ["CASH", "CARD", "EFT", "ACCOUNT"] as const
export const newLeg = (method = "CASH", amount = ""): Leg => ({ method, amount, tendered: "", ref: "" })

const cents = (n: number) => Math.round(n * 100)

/** What is still to be paid, in rand (negative when the legs add up to more than the total). */
export function legsRemaining(total: number, legs: Leg[]): number {
  return (cents(total) - legs.reduce((s, l) => s + cents(Number(l.amount) || 0), 0)) / 100
}

/** Why the legs cannot be charged yet, or null. The server checks again. */
export function splitProblem(total: number, legs: Leg[]): string | null {
  if (legs.length < 2) return "A split payment needs at least two parts."
  for (const l of legs) {
    const a = Number(l.amount)
    if (!Number.isFinite(a) || a <= 0) return "Every part needs an amount above zero."
    if (!LEG_METHODS.includes(l.method as (typeof LEG_METHODS)[number])) return "Choose how each part is paid."
    if (l.method === "CASH" && l.tendered !== "" && Number(l.tendered) < a) return "Cash handed over is less than that cash part."
  }
  const left = legsRemaining(total, legs)
  if (left > 0) return `R${left.toFixed(2)} is still to be paid.`
  if (left < 0) return `The parts are R${(-left).toFixed(2)} more than the total.`
  return null
}

export function legsBody(legs: Leg[]) {
  return legs.map((l) => ({
    paymentMethod: l.method,
    amount: Number(l.amount),
    amountTendered: l.method === "CASH" && l.tendered !== "" ? Number(l.tendered) : null,
    paymentRef: l.method === "CASH" ? null : l.ref.trim() || null,
  }))
}

// ── Held sales ──────────────────────────────────────────────────────────────

export interface HeldSale { id: string; heldAt: string; customer: string; lines: CartLine[] }
const KEY = "hf-pos-held-sales"
type Store = Pick<Storage, "getItem" | "setItem">
const store = (): Store | null => { try { return typeof localStorage === "undefined" ? null : localStorage } catch { return null } }

export function listHeld(s: Store | null = store()): HeldSale[] {
  try {
    const raw = s?.getItem(KEY)
    const v = raw ? JSON.parse(raw) : []
    return Array.isArray(v) ? v.filter((h) => h && Array.isArray(h.lines)) : []
  } catch { return [] }
}

function save(list: HeldSale[], s: Store | null) { try { s?.setItem(KEY, JSON.stringify(list.slice(0, 20))) } catch { /* private mode: held sales just aren't kept */ } }

/** Park a sale. Held sales live in this browser only; they are not sent anywhere and stock is not reserved. */
export function holdSale(lines: CartLine[], customer: string, s: Store | null = store(), now = new Date()): HeldSale | null {
  if (lines.length === 0) return null
  const h: HeldSale = { id: `${now.getTime()}-${Math.random().toString(36).slice(2, 7)}`, heldAt: now.toISOString(), customer, lines }
  save([h, ...listHeld(s)], s)
  return h
}

/** Take a held sale back (and forget it). */
export function resumeHeld(id: string, s: Store | null = store()): HeldSale | null {
  const all = listHeld(s)
  const h = all.find((x) => x.id === id) ?? null
  if (h) save(all.filter((x) => x.id !== id), s)
  return h
}

export function dropHeld(id: string, s: Store | null = store()): void { save(listHeld(s).filter((x) => x.id !== id), s) }
