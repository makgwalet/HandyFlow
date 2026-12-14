import { describe, expect, it } from 'vitest'
import { combine, groupByResource, hhmm, rowsFromServer, shiftDate, timeOf, weekError, weekPayload } from './diary.logic'

describe('weekly hours form', () => {
  it('starts from the single start/end time on every day when nothing is customised', () => {
    const rows = rowsFromServer([], false, '08:00:00', '16:30:00')
    expect(rows).toHaveLength(7)
    expect(rows.every(r => r.open && r.openTime === '08:00' && r.closeTime === '16:30')).toBe(true)
  })
  it('shows days with no saved hours as closed once customised', () => {
    const rows = rowsFromServer([{ weekday: 2, openTime: '09:00:00', closeTime: '17:00:00', breakStart: '12:00:00', breakEnd: '13:00:00' }], true, null, null)
    expect(rows.filter(r => r.open).map(r => r.weekday)).toEqual([2])
    expect(rows[1].breakStart).toBe('12:00')
  })
  it('refuses a bad week', () => {
    const base = rowsFromServer([], false, '09:00', '17:00')
    expect(weekError(base)).toBeNull()
    expect(weekError(base.map(r => ({ ...r, open: false })))).not.toBeNull()
    expect(weekError([{ ...base[0], openTime: '17:00', closeTime: '09:00' }])).toContain('opening time')
    expect(weekError([{ ...base[0], breakStart: '12:00', breakEnd: '' }])).toContain('both')
    expect(weekError([{ ...base[0], breakStart: '08:00', breakEnd: '09:30' }])).toContain('inside')
  })
  it('sends only open days, with empty breaks as null', () => {
    const rows = rowsFromServer([], false, '09:00', '17:00').map(r => (r.weekday > 5 ? { ...r, open: false } : r))
    const p = weekPayload(rows)
    expect(p).toHaveLength(5)
    expect(p[0].breakStart).toBeNull()
  })
})

describe('dates and grouping', () => {
  it('builds the text the server reads, with no time zone', () => {
    expect(combine('2026-12-15', '09:30')).toBe('2026-12-15T09:30:00')
    expect(hhmm('09:30:00')).toBe('09:30')
    expect(timeOf('2026-12-15T09:30:00')).toBe('09:30')
  })
  it('moves a date across a month and a year end', () => {
    expect(shiftDate('2026-12-31', 1)).toBe('2027-01-01')
    expect(shiftDate('2026-03-01', -1)).toBe('2026-02-28')
  })
  it('groups by resource, earliest first, cancelled last, keeping resources with no bookings', () => {
    const rs = [{ id: 'a', name: 'Anna' }, { id: 'b', name: 'Ben' }]
    const bs = [
      { id: '1', resourceId: 'a', resourceName: 'Anna', startDatetime: '2026-12-15T11:00:00', status: 'CONFIRMED' },
      { id: '2', resourceId: 'a', resourceName: 'Anna', startDatetime: '2026-12-15T09:00:00', status: 'CANCELLED' },
      { id: '3', resourceId: 'a', resourceName: 'Anna', startDatetime: '2026-12-15T10:00:00', status: 'CONFIRMED' },
    ]
    const g = groupByResource(bs, rs)
    expect(g.map(x => x.name)).toEqual(['Anna', 'Ben'])
    expect(g[0].bookings.map(b => b.id)).toEqual(['3', '1', '2'])
    expect(g[1].bookings).toHaveLength(0)
  })
})
