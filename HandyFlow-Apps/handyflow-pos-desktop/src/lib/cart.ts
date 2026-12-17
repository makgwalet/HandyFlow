import { round2, toCents, fromCents } from './money'

export interface CartLine {
  /** Catalogue item id; null for an item with none. */
  catalogueItemId: string | null
  itemName: string
  sku: string | null
  barcode: string | null
  qty: number
  /** The price the till shows, as in the last price list (VAT-inclusive or not, per the business setting). */
  unitPrice: number
  discountPct: number
  /** VAT rate in percent as of the last price list; used only for the offline fallback total. */
  vatRate: number
}

export interface Item {
  catalogueItemId: string
  itemName: string
  sku: string | null
  barcode: string | null
  sellingPrice: number
  vatRate: number
  qtyOnHand: number | null
}

/** Adds one of an item, or one more of it when already in the cart. */
export function addItem(cart: CartLine[], item: Item, qty = 1): CartLine[] {
  const at = cart.findIndex((l) => l.catalogueItemId === item.catalogueItemId && l.discountPct === 0)
  if (at >= 0) return cart.map((l, i) => (i === at ? { ...l, qty: l.qty + qty } : l))
  return [...cart, { catalogueItemId: item.catalogueItemId, itemName: item.itemName, sku: item.sku, barcode: item.barcode,
    qty, unitPrice: item.sellingPrice, discountPct: 0, vatRate: item.vatRate }]
}

/** Sets a line's quantity; zero or less removes it. A quantity is a positive number with at most three decimals. */
export function setQty(cart: CartLine[], index: number, qty: number): CartLine[] {
  if (!Number.isFinite(qty) || qty <= 0) return cart.filter((_, i) => i !== index)
  const q = Math.round(qty * 1000) / 1000
  return cart.map((l, i) => (i === index ? { ...l, qty: q } : l))
}

export interface Totals { subtotal: number; discount: number; vat: number; total: number }

/**
 * The till's own sums, used only when the server cannot be asked (offline). Online, the server's price-cart answer is the figure shown and charged.
 * `inclusive`: the shown price already holds VAT (the business setting). Rounded per line, in cents.
 */
export function localTotals(cart: CartLine[], inclusive: boolean): Totals {
  let subtotal = 0, discount = 0, vat = 0, total = 0
  for (const l of cart) {
    const gross = toCents(l.unitPrice * l.qty)
    const disc = Math.round(gross * (l.discountPct / 100))
    const afterDisc = gross - disc
    const rate = l.vatRate / 100
    let net: number, v: number, line: number
    if (inclusive) { line = afterDisc; net = Math.round(afterDisc / (1 + rate)); v = line - net }
    else { net = afterDisc; v = Math.round(afterDisc * rate); line = net + v }
    subtotal += net + disc; discount += disc; vat += v; total += line
  }
  return { subtotal: fromCents(subtotal), discount: fromCents(discount), vat: fromCents(vat), total: fromCents(total) }
}

/** The server's price-cart body: lines only. */
export function priceCartBody(cart: CartLine[]) {
  return { items: cart.map((l) => ({ catalogueItemId: l.catalogueItemId, itemName: l.itemName, qty: l.qty, unitPrice: l.unitPrice, discountPct: l.discountPct })) }
}

/** Change to give for cash: null while the amount handed over is missing or short. */
export function changeDue(total: number, tendered: number | null): number | null {
  if (tendered == null) return null
  const c = round2(tendered - total)
  return c < 0 ? null : c
}
