import { describe, it, expect } from 'vitest'
import { debtorName, filterRows, isDebtorsReport, overdueOf, overduePercent, sortRows, type DebtorRow } from './debtors.logic'

const r = (o: Partial<DebtorRow> = {}): DebtorRow => ({ customerId: 'c1', walkinName: null, invoices: 1, current: 0, d30: 0, d60: 0, d90: 0, d90p: 0, total: 0, ...o })
const names = { c1: 'Acme Mining', c2: 'Zulu Foods' }

describe('debtors logic', () => {
  it('knows the late amount of a row', () => { expect(overdueOf(r({ d30: 10.1, d60: 20.2, d90: 0, d90p: 5 }))).toBe(35.3) })
  it('gives the late share as a whole percent', () => { expect(overduePercent(650, 550)).toBe(85); expect(overduePercent(0, 0)).toBe(0) })
  it('names customers and walk-ins', () => {
    expect(debtorName(r(), names)).toBe('Acme Mining')
    expect(debtorName(r({ customerId: 'zz' }), names)).toBe('Customer')
    expect(debtorName(r({ customerId: null, walkinName: ' Joe ' }), names)).toBe('Joe')
    expect(debtorName(r({ customerId: null }), names)).toBe('Walk-in client')
  })
  it('filters by name and by late', () => {
    const rows = [r({ total: 5, current: 5 }), r({ customerId: 'c2', total: 9, d30: 9 })]
    expect(filterRows(rows, names, 'zulu', false)).toHaveLength(1)
    expect(filterRows(rows, names, '', true).map(x => x.customerId)).toEqual(['c2'])
    expect(filterRows(rows, names, '', false)).toHaveLength(2)
  })
  it('sorts by owed, late and name', () => {
    const rows = [r({ total: 5, current: 5 }), r({ customerId: 'c2', total: 9, d30: 9 })]
    expect(sortRows(rows, names, 'total', false)[0].customerId).toBe('c2')
    expect(sortRows(rows, names, 'name', true)[0].customerId).toBe('c1')
    expect(sortRows(rows, names, 'overdue', false)[0].customerId).toBe('c2')
  })
  it('only accepts a report with totals', () => {
    expect(isDebtorsReport({ asAt: '2026-11-30', rows: [], totals: { total: 0 } })).toBe(true)
    expect(isDebtorsReport({ rows: [] })).toBe(false)
    expect(isDebtorsReport(null)).toBe(false)
  })
})
