import { describe, expect, it } from 'vitest'
import { defaultRange, filterStock, isoDay, lowestFirst, rangeProblem, shortBy, type StockRow } from './manage'

const r = (o: Partial<StockRow>): StockRow => ({ id: o.itemName ?? 'x', itemName: 'X', qtyOnHand: 5, ...o })

describe('manage helpers', () => {
  it('uses the local day, not UTC, for today and the seven day default', () => {
    const d = new Date(2026, 11, 17, 0, 30)
    expect(isoDay(d)).toBe('2026-12-17')
    expect(defaultRange(d)).toEqual({ from: '2026-12-11', to: '2026-12-17' })
  })
  it('refuses a bad, backwards or over-long range', () => {
    expect(rangeProblem('', '2026-12-17')).toMatch(/Choose/)
    expect(rangeProblem('2026-12-17', '2026-12-16')).toMatch(/before/)
    expect(rangeProblem('2025-01-01', '2026-12-17')).toMatch(/366/)
    expect(rangeProblem('2026-01-01', '2026-12-17')).toBeNull()
  })
  it('filters stock on name, SKU or barcode', () => {
    const rows = [r({ itemName: 'Mug', sku: 'MG-1' }), r({ itemName: 'Tea', barcode: '600123' })]
    expect(filterStock(rows, 'mg-')).toHaveLength(1)
    expect(filterStock(rows, '6001')).toHaveLength(1)
    expect(filterStock(rows, '  ')).toHaveLength(2)
  })
  it('orders the most short item first and treats a missing level as not short', () => {
    expect(shortBy(r({ qtyOnHand: 2, reorderLevel: 10 }))).toBe(8)
    expect(shortBy(r({ qtyOnHand: 20, reorderLevel: 10 }))).toBe(0)
    expect(shortBy(r({ qtyOnHand: 2, reorderLevel: null }))).toBe(0)
    const sorted = lowestFirst([r({ itemName: 'A', qtyOnHand: 9, reorderLevel: 10 }), r({ itemName: 'B', qtyOnHand: 1, reorderLevel: 10 })])
    expect(sorted.map((x) => x.itemName)).toEqual(['B', 'A'])
  })
})
