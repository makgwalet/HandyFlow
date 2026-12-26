import { describe, expect, it } from 'vitest'
import { catalogue, history, marketplace } from './billing.fixtures'
import { changeFrom, dateText, dayBefore, discountText, eventText, lastMonths, matches, meterNote, plural, rand, stateNote } from './billing.format'

const plain = (s: string) => s.replace(/[\u00a0\u202f]/g, ' ').replace(',', '.')

describe('how things read', () => {
  it('money and dates', () => {
    expect(plain(rand('3020.07'))).toBe('R 3 020.07'); expect(plain(rand('-109.15'))).toBe('-R 109.15')
    expect(dateText('2027-03-01')).toBe('1 March 2027')
    expect(dateText('2027-02-28T21:59:59Z')).toBe('28 February 2027'); expect(dateText('2027-02-28T22:00:00Z')).toBe('1 March 2027')   // South African midnight
    expect(dayBefore('2027-03-01')).toBe('2027-02-28'); expect(plural(1, 'person', 'people')).toBe('1 person'); expect(discountText('VOLUME:5 modules')).toBe('Volume discount for 5 modules'); expect(discountText(null)).toBeNull()
  })
  it('states give dates and never a countdown', () => {
    const note = (k: string) => stateNote(marketplace.modules.find(m => m.key === k)!)
    expect(note('hr')).toBe('Free until 3 March 2027'); expect(note('clinic')).toBe('Ends on 28 February 2027. Your records are kept.'); expect(note('events')).toBe('Ended on 31 October 2026. Your records are kept.')
    expect(note('tasks')).toBe('Nothing has been entered yet'); expect(note('fuel')).toBeNull()
    expect(stateNote({ ...marketplace.modules.find(m => m.key === 'fuel')!, charged: false })).toBe('Came with your earlier plan. Not charged.')
  })
  it('history in words, also for a kind it does not know', () => {
    const name = (k: string) => catalogue.modules.find(m => m.key === k)?.shortName ?? k
    expect(history.items.map(e => eventText(e, name))).toEqual(['Removed Clinic', 'Changed the HandyFlow plan to Growth', 'A change to Tasks started'])
    expect(eventText({ ...history.items[0], kind: 'PAST_DUE', moduleKey: null }, name)).toBe('Past due')
  })
  it('usage: not measured is said as not measured', () => {
    const m = { key: 'STORAGE_MB', label: '', unit: 'MB', used: null, limit: null, percent: null, level: 'NO_LIMIT', forecast: null, monthly: false }
    expect(meterNote(m, true)).toMatch(/do not measure/); expect(meterNote({ ...m, used: 0 }, true)).toBe('No limit on your plan.'); expect(meterNote({ ...m, used: 5, limit: 5, level: 'AT_LIMIT' }, true)).toBe('You have reached the limit of your plan.')
    expect(lastMonths(new Date('2026-12-31T22:30:00Z'), 3)).toEqual(['2027-01', '2026-12', '2026-11'])   // already January in South Africa
  })
  it('a change is only read from the address when it is complete', () => {
    const of = (q: string) => changeFrom(new URLSearchParams(q))
    expect(of('kind=ADD_MODULE&module=fleet')).toMatchObject({ kind: 'ADD_MODULE', moduleKey: 'fleet' }); expect(of('kind=CHANGE_TIER&module=desk')).toBeNull(); expect(of('kind=REMOVE_MODULE&module=fleet')).toBeNull(); expect(of('')).toBeNull()
  })
  it('filters', () => {
    const f = { q: '', category: '', audience: '', state: '' }, [fuel] = catalogue.modules.filter(m => m.key === 'fuel'), s = marketplace.modules.find(m => m.key === 'fuel')
    expect(matches(fuel, s, f)).toBe(true); expect(matches(fuel, s, { ...f, q: ' DELIVERIES ' })).toBe(true); expect(matches(fuel, s, { ...f, state: 'CANCELLED' })).toBe(false); expect(matches(fuel, s, { ...f, audience: 'CLIENTS' })).toBe(false)
  })
})
