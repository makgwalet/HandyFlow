import { expect, it } from 'vitest'
import { definition, figure } from './measures.fixtures'
import { busy, cell, change, day, move, often, pageOf, say } from './measures.logic'

const plain = (s: string) => s.replace(/\u00a0|\u202f/g, ' ').replace(',', '.')

it('says a figure with its unit', () => {
  expect(plain(say('MONEY', '1234.50'))).toBe('R 1 234.50')
  expect(plain(say('MONEY', '-12.00'))).toBe('−R 12.00')
  expect(plain(say('RAND_A_LITRE', '3.09'))).toBe('R 3.09 a litre')
  expect(say('DAYS', '1.0')).toBe('1 day'); expect(plain(say('DAYS', '6.5'))).toBe('6.5 days'); expect(say('COUNT', '0')).toBe('0'); expect(plain(say('PERCENT', '12.5'))).toBe('12.5%')
})
it('shows an empty value as a dash and never as zero', () => { expect(cell('MONEY', null)).toBe('–'); expect(cell('NUMBER', undefined)).toBe('–'); expect(plain(cell('MONEY', '0.00'))).toBe('R 0.00') })
it('keeps a day the same day in every time zone', () => { expect(day('2026-12-01')).toMatch(/^0?1 Dec/) })
it('compares with the period before, or with the plan, and says which way is good', () => {
  expect(change(definition(), figure())).toEqual({ words: '20% more than the same days last month', tone: 'ok' })
  expect(change(definition({ good: 'LESS' }), figure())?.tone).toBe('bad')
  expect(change(definition(), figure({ value: '900.00' }))).toEqual({ words: '10% less than the same days last month', tone: 'bad' })
  expect(plain(change(definition(), figure({ target: '2400.00', value: '1200.00' }))!.words)).toBe('50% less than the plan of R 2 400.00')
  expect(change(definition(), figure({ value: '1000.00' }))).toEqual({ words: 'The same as the same days last month', tone: 'neutral' })
  expect(plain(change(definition(), figure({ previous: '0.00' }))!.words)).toBe('R 1 200.50 more than the same days last month')
  expect(change(definition(), figure({ previous: null }))).toBeNull()
  expect(change(definition(), figure({ state: 'NO_DATA', value: null }))).toBeNull()
})
it('arranges, addresses and names', () => {
  expect(move(['a', 'b', 'c'], 0, 1)).toEqual(['b', 'a', 'c']); expect(move(['a'], 0, -1)).toEqual(['a'])
  expect(pageOf('fuel.margin', { period: 'LAST_MONTH', unit: 'u1' })).toBe('/measures/fuel.margin?period=LAST_MONTH&unit=u1'); expect(pageOf('fuel.margin', {})).toBe('/measures/fuel.margin')
  expect(often('WEEKLY', 1)).toBe('Every Monday'); expect(often('MONTHLY', 5)).toBe('On day 5 of each month'); expect(busy(undefined)).toBe(false)
})
