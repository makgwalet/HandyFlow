import { describe, it, expect } from 'vitest'
import { isFullyInvoiced, isPartlyInvoiced, partTotal, percentError, readBilling } from './quoteBilling.logic'

describe('readBilling', () => {
  it('reads the server answer', () => {
    const b = readBilling({ billedPercent: 30, remainingPercent: 70, invoices: [{ invoiceId: 'i1', invoiceNumber: 'INV-1', percent: 30, total: 345, status: 'ISSUED' }] })
    expect(b.billedPercent).toBe(30); expect(b.remainingPercent).toBe(70); expect(b.invoices).toHaveLength(1)
    expect(isPartlyInvoiced(b)).toBe(true); expect(isFullyInvoiced(b)).toBe(false)
  })
  it('treats anything unexpected as nothing invoiced', () => {
    for (const raw of [undefined, null, {}, { id: 'q1' }, { billedPercent: 'x', invoices: [] }]) {
      expect(readBilling(raw)).toEqual({ billedPercent: 0, remainingPercent: 100, invoices: [] })
    }
  })
  it('knows when it is all invoiced', () => {
    const b = readBilling({ billedPercent: 100, invoices: [] })
    expect(isFullyInvoiced(b)).toBe(true); expect(isPartlyInvoiced(b)).toBe(false); expect(b.remainingPercent).toBe(0)
  })
})

describe('percentError', () => {
  it('accepts a part that is left', () => { expect(percentError('30', 100)).toBe(''); expect(percentError('12.5', 70)).toBe(''); expect(percentError('70', 70)).toBe('') })
  it('refuses nonsense', () => {
    for (const p of ['', '0', '-5', 'abc', '10.555', '7,5']) expect(percentError(p, 100)).not.toBe('')
  })
  it('says how much is left', () => { expect(percentError('80', 70)).toBe('Only 70% of this quote is left to invoice.') })
})

describe('partTotal', () => { it('is a share of the quote to the cent', () => { expect(partTotal(1533.33, 30)).toBe(460) ; expect(partTotal(1000, 12.5)).toBe(125) }) })
