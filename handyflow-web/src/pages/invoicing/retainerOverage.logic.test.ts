import { describe, it, expect } from 'vitest'
import { createLabel, hasOverageToShow, hoursText, isOverageView, type OverageView } from './retainerOverage.logic'

const v = (o: Partial<OverageView> = {}): OverageView => ({ retainerId: 'r', committed: 40, consumed: 45.5, billed: 0, unbilled: 5.5, ratePerHour: 250, amountExVat: 1375, problem: null, invoices: [], ...o })

describe('retainer overage logic', () => {
  it('writes hours plainly', () => { expect(hoursText(5.5)).toBe('5.5'); expect(hoursText(2)).toBe('2'); expect(hoursText(0.254)).toBe('0.25') })
  it('words the button', () => {
    expect(createLabel(v())).toBe('Create a draft for 5.5 extra hours')
    expect(createLabel(v({ unbilled: 1 }))).toBe('Create a draft for 1 extra hour')
  })
  it('offers no button when it cannot be made or there is nothing to bill', () => {
    expect(createLabel(v({ problem: 'Issue the retainer invoice first.' }))).toBeNull()
    expect(createLabel(v({ unbilled: 0 }))).toBeNull()
  })
  it('shows the panel only when there is something to say', () => {
    expect(hasOverageToShow(v({ unbilled: 0 }))).toBe(false)
    expect(hasOverageToShow(v())).toBe(true)
    expect(hasOverageToShow(v({ unbilled: 0, invoices: [{ invoiceId: 'i', invoiceNumber: 'N', status: 'DRAFT', hours: 2, total: 575 }] }))).toBe(true)
  })
  it('only accepts a real view', () => { expect(isOverageView(v())).toBe(true); expect(isOverageView({})).toBe(false); expect(isOverageView(null)).toBe(false) })
})
