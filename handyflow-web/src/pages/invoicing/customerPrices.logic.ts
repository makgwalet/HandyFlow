// src/pages/invoicing/customerPrices.logic.ts
//
// What a customer is charged for catalogue items when they buy on a price list. Anything unexpected from the server means
// "the normal prices", so a quote can always be written.

export interface PriceListOption { id: string; name: string; defaultList: boolean }
export interface CustomerPrice { price: number; onList: boolean }

export function readLists(raw: unknown): PriceListOption[] {
  if (!Array.isArray(raw)) return []
  return raw.filter(l => l && typeof l.id === "string" && typeof l.name === "string")
    .map(l => ({ id: l.id as string, name: l.name as string, defaultList: !!l.defaultList }))
}

/** The assignment the server returns: an object with the list's id and name, or nothing. */
export function readAssignment(raw: unknown): { priceListId: string; name: string } | null {
  const r = raw as { priceListId?: unknown; name?: unknown } | null
  return r && typeof r.priceListId === "string" ? { priceListId: r.priceListId, name: typeof r.name === "string" ? r.name : "" } : null
}

export function readPrices(raw: unknown): Record<string, CustomerPrice> {
  const out: Record<string, CustomerPrice> = {}
  if (!Array.isArray(raw)) return out
  for (const p of raw as { itemId?: unknown; price?: unknown; onList?: unknown }[]) {
    if (p && typeof p.itemId === "string" && Number.isFinite(Number(p.price))) out[p.itemId] = { price: Number(p.price), onList: !!p.onList }
  }
  return out
}

/** The price to put on a line for this item: the customer's, or the item's normal price. */
export const priceFor = (item: { id: string; defaultPrice: number }, prices: Record<string, CustomerPrice>) =>
  item.id in prices ? prices[item.id].price : Number(item.defaultPrice)
