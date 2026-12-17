import { describe, expect, it } from 'vitest'
import { addItem, changeDue, localTotals, priceCartBody, setQty, type Item } from './cart'
import { parseAmount, rand } from './money'
import { ScanDetector } from './scan'

const mug: Item = { catalogueItemId: 'c1', itemName: 'Mug', sku: 'M1', barcode: '600111', sellingPrice: 115, vatRate: 15, qtyOnHand: 5 }

describe('money', () => {
  it('formats rand with a space for thousands', () => {
    expect(rand(1234.5)).toBe('R 1 234.50')
    expect(rand(0)).toBe('R 0.00')
    expect(rand(-20)).toBe('-R 20.00')
    expect(rand('99.999')).toBe('R 100.00')
  })
  it('refuses commas and junk when parsing typed money', () => {
    expect(parseAmount('12.50')).toBe(12.5)
    expect(parseAmount(' 1 250 ')).toBe(1250)
    expect(parseAmount('1,250')).toBeNull()
    expect(parseAmount('12.345')).toBeNull()
    expect(parseAmount('-5')).toBeNull()
    expect(parseAmount('')).toBeNull()
  })
})

describe('cart', () => {
  it('adds an item once and counts more of it', () => {
    let c = addItem([], mug); c = addItem(c, mug)
    expect(c).toHaveLength(1); expect(c[0].qty).toBe(2)
  })
  it('removes a line when the quantity is set to zero or less, and keeps three decimals', () => {
    const c = addItem([], mug)
    expect(setQty(c, 0, 0)).toHaveLength(0)
    expect(setQty(c, 0, 1.23456)[0].qty).toBe(1.235)
    expect(setQty(c, 0, NaN)).toHaveLength(0)
  })
  it('works out inclusive totals in cents', () => {
    const t = localTotals(addItem([], mug, 2), true)
    expect(t.total).toBe(230); expect(t.vat).toBe(30); expect(t.subtotal).toBe(200)
  })
  it('works out exclusive totals with a line discount', () => {
    const c = addItem([], { ...mug, sellingPrice: 100 }); c[0].discountPct = 10
    const t = localTotals(c, false)
    expect(t.discount).toBe(10); expect(t.vat).toBe(13.5); expect(t.total).toBe(103.5)
  })
  it('sends only the lines to the pricing call', () => {
    expect(priceCartBody(addItem([], mug))).toEqual({ items: [{ catalogueItemId: 'c1', itemName: 'Mug', qty: 1, unitPrice: 115, discountPct: 0 }] })
  })
  it('gives change only when enough was handed over', () => {
    expect(changeDue(115, 200)).toBe(85)
    expect(changeDue(115, 100)).toBeNull()
    expect(changeDue(115, null)).toBeNull()
  })
})

describe('scanner', () => {
  it('takes fast keys ending in Enter as a scan', () => {
    const d = new ScanDetector(); let out: string | null = null
    '6001234'.split('').forEach((k, i) => d.key(k, 1000 + i * 10)); out = d.key('Enter', 1100)
    expect(out).toBe('6001234')
  })
  it('drops slow hand typing, and short codes', () => {
    const d = new ScanDetector()
    '6001234'.split('').forEach((k, i) => d.key(k, 1000 + i * 400))
    expect(d.key('Enter', 5000)).toBeNull()   // each slow key started afresh, so only one key was left
    const e = new ScanDetector(); e.key('1', 0); e.key('2', 10)
    expect(e.key('Enter', 20)).toBeNull()
  })
})
