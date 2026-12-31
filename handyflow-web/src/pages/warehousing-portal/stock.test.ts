import { describe, it, expect } from 'vitest'
import { byItem } from './stock'

const row = (over: object) => ({ id: 'r', itemId: 'aaaaaaaa-1', sku: 'MZ-1', description: 'Water', uom: 'CASE', qtyOnHand: 10, qtyAllocated: 4, available: 6, ...over })
describe('stock of a warehousing client', () => {
  it('is added up for each item over the places it lies in, by name', () => {
    expect(byItem([row({}), row({ id: 'r2', qtyOnHand: 5, qtyAllocated: 0, available: 5 }), row({ itemId: 'b', description: 'Ale', sku: null })]).map(i => [i.name, i.sku, i.onHand, i.allocated, i.available]))
      .toEqual([['Ale', null, 10, 4, 6], ['Water', 'MZ-1', 15, 4, 11]])
  })
  it('names an item without a description by its code, and never leaves a name out', () => {
    expect(byItem([row({ description: null })])[0]).toMatchObject({ name: 'MZ-1', sku: null })
    expect(byItem([row({ description: null, sku: null })])[0].name).toBe('Item aaaaaaaa')
  })
})
