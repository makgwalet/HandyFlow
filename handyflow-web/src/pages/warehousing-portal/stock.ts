// src/pages/warehousing-portal/stock.ts — the server gives stock per place; a client wants it per item.
export interface StockRow { id: string; itemId: string; sku: string | null; description: string | null; uom: string | null; qtyOnHand: number; qtyAllocated: number; available: number }
export interface StockItem { itemId: string; name: string; sku: string | null; uom: string | null; onHand: number; allocated: number; available: number }

export function byItem(rows: StockRow[]): StockItem[] {
  const items = new Map<string, StockItem>()
  for (const r of rows) {
    const i = items.get(r.itemId) ?? { itemId: r.itemId, name: r.description || r.sku || `Item ${r.itemId.slice(0, 8)}`, sku: r.description ? r.sku : null, uom: r.uom, onHand: 0, allocated: 0, available: 0 }
    i.onHand += Number(r.qtyOnHand); i.allocated += Number(r.qtyAllocated); i.available += Number(r.available)
    items.set(r.itemId, i)
  }
  return [...items.values()].sort((a, b) => a.name.localeCompare(b.name))
}
