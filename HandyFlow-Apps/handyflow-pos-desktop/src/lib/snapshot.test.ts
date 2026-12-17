import { describe, expect, it } from 'vitest'
import { MemoryKV } from './queue'
import { loadPrices, savePrices, searchItems } from './snapshot'
import { chooseTotals } from './price'
import type { Item } from './cart'

const items: Item[] = [
  { catalogueItemId: '1', itemName: 'Blue Mug', sku: 'MUG-B', barcode: '6001', sellingPrice: 50, vatRate: 15, qtyOnHand: 3 },
  { catalogueItemId: '2', itemName: 'Red Mug', sku: 'MUG-R', barcode: '6002', sellingPrice: 50, vatRate: 15, qtyOnHand: 3 },
  { catalogueItemId: '3', itemName: 'Plate', sku: null, barcode: null, sellingPrice: 30, vatRate: 0, qtyOnHand: null },
]

describe('price list', () => {
  it('survives a restart and ignores damaged storage', () => {
    const kv = new MemoryKV(); savePrices(kv, { at: '2026-12-17T08:00:00Z', pricesIncludeVat: true, items, skipped: 2 })
    expect(loadPrices(kv)?.items).toHaveLength(3)
    kv.set('hf-pos.prices', '{not json'); expect(loadPrices(kv)).toBeNull()
  })
  it('finds by name, SKU or exact barcode', () => {
    expect(searchItems(items, 'mug').map((i) => i.catalogueItemId)).toEqual(['1', '2'])
    expect(searchItems(items, '6002').map((i) => i.catalogueItemId)).toEqual(['2'])
    expect(searchItems(items, 'mug-b').map((i) => i.catalogueItemId)).toEqual(['1'])
    expect(searchItems(items, '600')).toHaveLength(0)
    expect(searchItems(items, '')).toHaveLength(3)
  })
})

describe('chooseTotals', () => {
  const local = { subtotal: 1, discount: 0, vat: 0.15, total: 1.15 }
  it('uses the server figures whole, or the local ones whole', () => {
    expect(chooseTotals(local, { subtotal: '2', discount: '0', vat: '0.3', total: '2.30' })).toEqual({ subtotal: 2, discount: 0, vat: 0.3, total: 2.3, fromServer: true })
    expect(chooseTotals(local, null)).toMatchObject({ total: 1.15, fromServer: false })
  })
})
