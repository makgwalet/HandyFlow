import { describe, it, expect } from 'vitest'
import { discountOf, documentTotals, lineError, lineTotalOf, toPayload, formFromDocument, blankLine, emptyForm, DEFAULT_TREATMENT } from './document.logic'

const line = (o: any = {}) => ({ ...blankLine(), description: 'Pipe', quantity: '10', unitPrice: '100', ...o })

describe('line discounts', () => {
  it('reads percent', () => {
    expect(discountOf('')).toBe(0)
    expect(discountOf(undefined)).toBe(0)
    expect(discountOf('12.5')).toBe(12.5)
    expect(discountOf('100')).toBe(100)
    expect(discountOf('100.5')).toBeNull()
    expect(discountOf('-1')).toBeNull()
    expect(discountOf('abc')).toBeNull()
    expect(discountOf('1.234')).toBeNull()
  })
  it('takes it off the line, and VAT follows the discounted total', () => {
    expect(lineTotalOf(line({ discount: '10' }))).toBe(900)
    expect(lineTotalOf(line())).toBe(1000)
    expect(documentTotals([line({ discount: '10' })], DEFAULT_TREATMENT)).toEqual({ subtotal: 900, vat: 135, total: 1035 })
    expect(lineTotalOf(line({ quantity: '1', unitPrice: '50', discount: '33.34' }))).toBe(33.33)
  })
  it('flags a bad discount', () => {
    expect(lineError(line({ discount: '101' }), 0)).toContain('discount')
    expect(lineError(line({ discount: '5' }), 0)).toBeNull()
  })
  it('sends it only when there is one, and reads it back', () => {
    const f = { ...emptyForm(), clientType: 'walkin' as const, walkinName: 'W', title: 'T', lines: [line({ discount: '10' }), line()] }
    const p = toPayload(f as any, DEFAULT_TREATMENT)
    expect(p.lines[0].discountPercent).toBe(10)
    expect(p.lines[1].discountPercent).toBeUndefined()
    const back = formFromDocument({ customerId: null, lineItems: [{ description: 'a', quantity: 1, unitPrice: 5, vatRate: 15, discountPercent: 10 }, { description: 'b', quantity: 1, unitPrice: 5, vatRate: 15 }] })
    expect(back.lines[0].discount).toBe('10')
    expect(back.lines[1].discount).toBe('')
  })
})
