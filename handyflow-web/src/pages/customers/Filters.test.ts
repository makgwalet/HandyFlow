import { readFileSync } from 'node:fs'
import { describe, it, expect } from 'vitest'
import { DEFAULT_SORT, SORT_CHOICES, ownerLabel, ownerNames, sortOrDefault, NO_FILTERS, applyFilters, filterCount, isFiltered } from './filters.logic'

describe('list filters', () => {
  it('sends nothing when nothing is chosen', () => {
    const p = new URLSearchParams()
    applyFilters(p, NO_FILTERS)
    expect(p.toString()).toBe('')
    expect(isFiltered(NO_FILTERS)).toBe(false)
    expect(filterCount(NO_FILTERS)).toBe(0)
  })

  it('sends each choice and counts them', () => {
    const f = { type: 'LEAD', status: 'ACTIVE', source: 'WEBSITE', tag: ' vip ', unowned: true, ownerId: '' }
    const p = new URLSearchParams()
    applyFilters(p, f)
    expect(Object.fromEntries(p)).toEqual({ type: 'LEAD', status: 'ACTIVE', source: 'WEBSITE', tag: 'vip', unowned: 'true' })
    expect(isFiltered(f)).toBe(true)
    expect(filterCount(f)).toBe(5)
  })

  it('a blank tag is not a filter', () => {
    expect(isFiltered({ ...NO_FILTERS, tag: '   ' })).toBe(false)
  })

  it('the page sends them, starts again at page one, and keys the cache on them', () => {
    const src = readFileSync('src/pages/customers/CustomersPage.tsx', 'utf8')
    expect(src).toContain('applyFilters(params, filters)')
    expect(src).toContain("queryKey: ['customers', 'active', debouncedSearch, page, filterKey, sort]")
    expect(src).toContain('setSearchSeen(debouncedSearch + filterKey + sort); setPage(0)')
  })

  it('sorting offers only what the server accepts, and falls back to name', () => {
    const fields = SORT_CHOICES.map(c => c.id.split(',')[0])
    expect(fields.every(f => ['name', 'createdAt', 'updatedAt'].includes(f))).toBe(true)
    expect(sortOrDefault('createdAt,desc')).toBe('createdAt,desc')
    expect(sortOrDefault('taxNumber,asc')).toBe(DEFAULT_SORT)
  })

  it('the page sends the chosen sort and goes back to page one when it changes', () => {
    const src = readFileSync('src/pages/customers/CustomersPage.tsx', 'utf8')
    expect(src).toContain('sort: sortOrDefault(sort)')
    expect(src).toContain('debouncedSearch + filterKey + sort')
  })

  it('an owner choice is sent, and "nobody owns it" wins over it', () => {
    const p = new URLSearchParams(); applyFilters(p, { ...NO_FILTERS, ownerId: 'u1' })
    expect(Object.fromEntries(p)).toEqual({ ownerId: 'u1' })
    expect(isFiltered({ ...NO_FILTERS, ownerId: 'u1' })).toBe(true)
    expect(filterCount({ ...NO_FILTERS, ownerId: 'u1' })).toBe(1)
    const q = new URLSearchParams(); applyFilters(q, { ...NO_FILTERS, ownerId: 'u1', unowned: true })
    expect(Object.fromEntries(q)).toEqual({ unowned: 'true' })
    expect(filterCount({ ...NO_FILTERS, ownerId: 'u1', unowned: true })).toBe(1)
  })

  it('names owners, and says so when there is none or the user is gone', () => {
    const names = ownerNames([{ id: 'u1', firstName: 'Thandi', lastName: 'Zulu' }, { id: 'u2', email: 'a@b.co' }])
    expect(ownerLabel(names, 'u1')).toBe('Thandi Zulu')
    expect(ownerLabel(names, 'u2')).toBe('a@b.co')
    expect(ownerLabel(names, 'u9')).toBe('Former user')
    expect(ownerLabel(names, null)).toBe('Nobody')
  })
})
