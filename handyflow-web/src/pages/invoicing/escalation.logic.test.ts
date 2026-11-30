import { describe, it, expect } from 'vitest'
import { escalationError, plusYears, round2, toPayload, todaySA, totalsAt } from './escalation.logic'

const T = '2026-11-30'
describe('escalationError', () => {
  it('accepts a sensible increase and a blank form (turn off)', () => {
    expect(escalationError('7.5', '2027-03-01', T)).toBe('')
    expect(escalationError('', '', T)).toBe('')
  })
  it('asks for whichever half is missing', () => {
    expect(escalationError('', '2027-03-01', T)).toMatch(/percentage/i)
    expect(escalationError('7', '', T)).toMatch(/date/i)
  })
  it('refuses nonsense percentages', () => {
    for (const p of ['0', '-3', '101', '7.555', 'abc', '7,5']) expect(escalationError(p, '2027-03-01', T)).not.toBe('')
  })
  it('wants a future date within five years', () => {
    expect(escalationError('7', T, T)).toMatch(/future/i)
    expect(escalationError('7', '2026-01-01', T)).toMatch(/future/i)
    expect(escalationError('7', '2032-01-01', T)).toMatch(/5 years/i)
    expect(escalationError('7', '2031-11-30', T)).toBe('')
  })
})

describe('totalsAt', () => {
  const lines: any[] = [{ description: 'Rental', quantity: 1, unitPrice: 1000, vatRate: 15, lineTotal: 1150 }]
  it('matches the current total at 0%', () => { expect(totalsAt(lines)).toEqual({ subtotal: 1000, vat: 150, total: 1150 }) })
  it('raises each unit price to the cent, then adds VAT', () => {
    expect(totalsAt(lines, 7.5)).toEqual({ subtotal: 1075, vat: 161.25, total: 1236.25 })
    const odd: any[] = [{ description: 'a', quantity: 3, unitPrice: 99.99, vatRate: 15, lineTotal: 0 }]
    expect(totalsAt(odd, 0.54)).toEqual({ subtotal: 301.59, vat: 45.24, total: 346.83 })
  })
  it('treats a missing VAT rate as 15% and zero-rated lines as no VAT', () => {
    expect(totalsAt([{ description: 'a', quantity: 2, unitPrice: 50, lineTotal: 0 } as any], 10).total).toBe(126.5)
    expect(totalsAt([{ description: 'a', quantity: 1, unitPrice: 100, vatRate: 0, lineTotal: 0 } as any], 10).total).toBe(110)
  })
})

describe('helpers', () => {
  it('moves a date by years and keeps 29 February sensible', () => {
    expect(plusYears('2026-11-30', 5)).toBe('2031-11-30')
    expect(plusYears('2024-02-29', 1)).toBe('2025-02-28')
  })
  it('rounds half up to the cent', () => { expect(round2(1.005)).toBe(1.01) })
  it('builds the request, sending nulls to turn it off', () => {
    expect(toPayload('7.5', '2027-03-01')).toEqual({ percent: 7.5, firstOn: '2027-03-01' })
    expect(toPayload(' ', '')).toEqual({ percent: null, firstOn: null })
  })
  it('reads today in South African time', () => {
    expect(todaySA(new Date('2026-11-30T22:30:00Z'))).toBe('2026-12-01')
    expect(todaySA(new Date('2026-11-30T21:30:00Z'))).toBe('2026-11-30')
  })
})
