import { describe, it, expect } from 'vitest'
import { staffName, ownerLabel, bulkOwnerSummary, bulkGenerateSummary, rangeText, canPrev, canNext, toggleAll } from './flowRules'

describe('flowRules', () => {
  const staff = [{ id: 'u1', firstName: 'Thandi', lastName: 'Nkosi' }, { id: 'u2', email: 'a@b.co.za' }]

  it('names a person, falling back to the email', () => {
    expect(staffName(staff[0])).toBe('Thandi Nkosi')
    expect(staffName(staff[1])).toBe('a@b.co.za')
    expect(staffName(undefined)).toBe('')
  })

  it('says who looks after a client', () => {
    expect(ownerLabel(null, staff)).toBe('Nobody yet')
    expect(ownerLabel('u1', staff)).toBe('Thandi Nkosi')
    expect(ownerLabel('gone', staff)).toMatch(/no longer listed/)
  })

  it('words the bulk results', () => {
    expect(bulkOwnerSummary({ done: 3, failed: 0, created: 0, failures: [] })).toBe('3 clients updated.')
    expect(bulkOwnerSummary({ done: 1, failed: 2, created: 0, failures: [] })).toBe('1 client updated, 2 could not be changed.')
    expect(bulkGenerateSummary({ done: 2, failed: 0, created: 14, failures: [] })).toBe('Deadlines worked out for 2 clients, 14 new deadlines made.')
    expect(bulkGenerateSummary({ done: 1, failed: 1, created: 1, failures: [] })).toBe('Deadlines worked out for 1 client, 1 new deadline made. 1 need attention.')
  })

  it('shows the range and knows when there are more pages', () => {
    const p = { number: 1, totalPages: 3, totalElements: 55, size: 20 }
    expect(rangeText(p, 20)).toBe('21-40 of 55')
    expect(rangeText({ number: 2, totalPages: 3, totalElements: 55, size: 20 }, 15)).toBe('41-55 of 55')
    expect(rangeText({ number: 0, totalPages: 0, totalElements: 0, size: 20 }, 0)).toBe('')
    expect(canPrev(p)).toBe(true)
    expect(canNext(p)).toBe(true)
    expect(canNext({ ...p, number: 2 })).toBe(false)
    expect(canPrev({ ...p, number: 0 })).toBe(false)
  })

  it('ticks all on screen, then unticks them, keeping ticks from other pages', () => {
    const on = toggleAll(['a', 'b'], new Set(['z']))
    expect([...on].sort()).toEqual(['a', 'b', 'z'])
    const off = toggleAll(['a', 'b'], on)
    expect([...off]).toEqual(['z'])
  })
})
