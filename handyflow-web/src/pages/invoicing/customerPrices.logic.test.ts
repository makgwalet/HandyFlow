import { describe, it, expect } from 'vitest'
import { priceFor, readAssignment, readLists, readPrices } from './customerPrices.logic'

describe('customer price helpers', () => {
  it('reads the lists and ignores junk', () => {
    expect(readLists([{ id: 'a', name: 'Trade', defaultList: false }, { id: 'b', name: 'Retail', defaultList: true }, { nope: 1 }, null]))
      .toEqual([{ id: 'a', name: 'Trade', defaultList: false }, { id: 'b', name: 'Retail', defaultList: true }])
    expect(readLists({ id: 'x' })).toEqual([])
  })
  it('reads the assignment, or nothing', () => {
    expect(readAssignment({ priceListId: 'a', name: 'Trade' })).toEqual({ priceListId: 'a', name: 'Trade' })
    for (const raw of [null, undefined, [], {}, { name: 'x' }]) expect(readAssignment(raw)).toBeNull()
  })
  it('reads prices by item', () => {
    expect(readPrices([{ itemId: 'i1', price: 80, onList: true }, { itemId: 'i2', price: '50.5', onList: false }, { itemId: 'i3', price: 'x' }]))
      .toEqual({ i1: { price: 80, onList: true }, i2: { price: 50.5, onList: false } })
    expect(readPrices({ itemId: 'i1' })).toEqual({})
  })
  it("uses the customer's price when there is one, else the normal price", () => {
    const prices = { i1: { price: 80, onList: true }, z: { price: 0, onList: true } }
    expect(priceFor({ id: 'i1', defaultPrice: 100 }, prices)).toBe(80)
    expect(priceFor({ id: 'i2', defaultPrice: 100 }, prices)).toBe(100)
    expect(priceFor({ id: 'z', defaultPrice: 100 }, prices)).toBe(0)
    expect(priceFor({ id: 'i1', defaultPrice: 100 }, {})).toBe(100)
  })
})
