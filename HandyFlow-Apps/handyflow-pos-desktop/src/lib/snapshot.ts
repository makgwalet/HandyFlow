import type { Item } from './cart'
import type { KV } from './queue'

/** `version` and `serverAt` are present when the list came from the server's offline snapshot. */
export interface PriceList { at: string; pricesIncludeVat: boolean; items: Item[]; skipped: number; version?: string; serverAt?: string }
const KEY = 'hf-pos.prices'

export function savePrices(kv: KV, list: PriceList): void { kv.set(KEY, JSON.stringify(list)) }

export function loadPrices(kv: KV): PriceList | null {
  try {
    const v = JSON.parse(kv.get(KEY) ?? 'null')
    return v && Array.isArray(v.items) && typeof v.at === 'string' ? v : null
  } catch { return null }
}

/** Items matching what was typed: name, SKU or barcode, case-insensitive. A barcode must match exactly. At most `max`. */
export function searchItems(items: Item[], text: string, max = 40): Item[] {
  const t = text.trim().toLowerCase()
  if (!t) return items.slice(0, max)
  const exact = items.filter((i) => i.barcode === text.trim() || (i.sku ?? '').toLowerCase() === t)
  if (exact.length) return exact.slice(0, max)
  return items.filter((i) => i.itemName.toLowerCase().includes(t) || (i.sku ?? '').toLowerCase().includes(t)).slice(0, max)
}
