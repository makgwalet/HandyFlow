import { describe, expect, it } from 'vitest'
import { deletedRange, deletedUrl, pageAfterRestore } from './deleted.logic'

describe('deleted customers paging', () => {
  it('asks for the page, 50 at a time, with no sort', () => {
    expect(deletedUrl(0)).toBe('/api/v1/crm/customers/deleted?page=0&size=50')
    expect(deletedUrl(2)).toContain('page=2')
    expect(deletedUrl(-1)).toContain('page=0')
    expect(deletedUrl(1)).not.toContain('sort')
  })
  it('describes the range', () => {
    expect(deletedRange(0, 50, 120)).toBe('1–50 of 120')
    expect(deletedRange(2, 20, 120)).toBe('101–120 of 120')
    expect(deletedRange(0, 0, 0)).toBe('')
  })
  it('steps back when the last row of a later page is restored', () => {
    expect(pageAfterRestore(2, 1)).toBe(1)
    expect(pageAfterRestore(0, 1)).toBe(0)
    expect(pageAfterRestore(2, 30)).toBe(2)
  })
})
