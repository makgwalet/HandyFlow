import type { CartLine } from './cart'
import type { KV } from './queue'

export interface HeldSale { id: string; label: string; at: string; cart: CartLine[]; customer: { id: string; name: string } | null }
const KEY = 'hf-pos.held'
export const MAX_HELD = 20

/**
 * Sales set aside while the customer fetches something. Kept on this till only (the server has no idea of them), so nothing here touches
 * stock or takings. Recalling a sale takes it off the list.
 */
export class HoldStore {
  constructor(private readonly kv: KV) {}

  list(): HeldSale[] {
    try { const v = JSON.parse(this.kv.get(KEY) ?? '[]'); return Array.isArray(v) ? v : [] } catch { return [] }
  }

  hold(sale: Omit<HeldSale, 'at'>, now = new Date()): string | null {
    const all = this.list()
    if (!sale.cart.length) return 'There is nothing in the cart to hold'
    if (all.length >= MAX_HELD) return `This till can hold ${MAX_HELD} sales. Recall or clear one first`
    this.kv.set(KEY, JSON.stringify([...all, { ...sale, label: sale.label.trim() || `Sale ${all.length + 1}`, at: now.toISOString() }]))
    return null
  }

  recall(id: string): HeldSale | null {
    const all = this.list(); const hit = all.find((h) => h.id === id)
    if (!hit) return null
    this.kv.set(KEY, JSON.stringify(all.filter((h) => h.id !== id)))
    return hit
  }

  clear(id: string): void { this.kv.set(KEY, JSON.stringify(this.list().filter((h) => h.id !== id))) }
}
