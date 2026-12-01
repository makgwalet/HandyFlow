import { describe, expect, it } from 'vitest'
import { cleanTag, createCandidate, mergeTagOptions } from './tags.logic'

const cat = [{ value: 'vip', label: 'VIP', color: 'c1' }]

describe('tags', () => {
  it('cleans like the server does', () => {
    expect(cleanTag('  Key   Account ')).toBe('key account')
    expect(cleanTag('R&D')).toBe('r&d')
    expect(cleanTag('')).toBeNull()
    expect(cleanTag('x'.repeat(51))).toBeNull()
    expect(cleanTag('a/b')).toBeNull()
    expect(cleanTag('<b>')).toBeNull()
  })
  it('offers the catalogue plus every tag already in use', () => {
    const o = mergeTagOptions(cat, [{ tag: 'vip', count: 9 }, { tag: 'solar', count: 4 }], 'grey')
    expect(o.map(x => x.value)).toEqual(['vip', 'solar'])
    expect(o[1]).toEqual({ value: 'solar', label: 'solar', color: 'grey' })
  })
  it('offers Create only for a valid tag that is not listed yet', () => {
    const o = mergeTagOptions(cat, [{ tag: 'solar', count: 1 }], 'grey')
    expect(createCandidate('Wind Farm', o)).toBe('wind farm')
    expect(createCandidate('SOLAR', o)).toBeNull()
    expect(createCandidate('vip', o)).toBeNull()
    expect(createCandidate('a/b', o)).toBeNull()
    expect(createCandidate('  ', o)).toBeNull()
  })
})
