import { describe, it, expect } from 'vitest'
import { barPercent, isSalesReport, lineLabel, monthLabel, netOf, periodProblem, salesQuery } from './sales.logic'

describe('sales logic', () => {
  it('nets credit notes off invoiced', () => { expect(netOf({ invoiced: 1000.1, credited: 100.05 })).toBe(900.05) })
  it('names months', () => { expect(monthLabel('2026-11')).toBe('November 2026'); expect(monthLabel('2026-13')).toBe('2026-13'); expect(monthLabel(null)).toBe('') })
  it('names customers and walk-ins', () => {
    expect(lineLabel({ key: 'c1' }, 'CUSTOMER', { c1: 'Acme' })).toBe('Acme')
    expect(lineLabel({ key: 'zz' }, 'CUSTOMER', {})).toBe('Customer')
    expect(lineLabel({ key: null }, 'CUSTOMER', {})).toBe('Walk-in clients')
    expect(lineLabel({ key: '2026-01' }, 'MONTH', {})).toBe('January 2026')
  })
  it('sizes bars against the biggest line and hides them for negative sales', () => {
    expect(barPercent(50, 100)).toBe(50); expect(barPercent(0.1, 1000)).toBe(1); expect(barPercent(-5, 100)).toBe(0); expect(barPercent(5, 0)).toBe(0)
  })
  it('builds the query', () => { expect(salesQuery('2026-01-01', '2026-11-30', 'CUSTOMER')).toBe('groupBy=customer&from=2026-01-01&to=2026-11-30') })
  it('checks the period', () => {
    expect(periodProblem('2026-01-01', '2026-01-01')).toBeNull()
    expect(periodProblem('', '2026-01-01')).toMatch(/Choose/)
    expect(periodProblem('2026-02-01', '2026-01-01')).toMatch(/before/)
  })
  it('only accepts a report with totals', () => {
    expect(isSalesReport({ from: 'a', lines: [], totals: { net: 0 } })).toBe(true)
    expect(isSalesReport({ lines: [] })).toBe(false)
  })
})
