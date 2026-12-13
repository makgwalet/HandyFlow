import { describe, it, expect } from 'vitest'
import { accessSummary, toggleNamed } from './confidentialityRules'

describe('confidentiality card rules', () => {
  it('adds and removes a named person, never the creator', () => {
    expect(toggleNamed([], 'b', 'a')).toEqual(['b'])
    expect(toggleNamed(['b'], 'b', 'a')).toEqual([])
    expect(toggleNamed(['b'], 'a', 'a')).toEqual(['b'])
  })
  it('says who can open it', () => {
    const name = (id: string) => ({ a: 'Ann', b: 'Ben' } as Record<string, string>)[id]
    expect(accessSummary({ confidential: false, creator: 'a', named: [], canChange: true }, name)).toMatch(/Everyone/)
    expect(accessSummary({ confidential: true, creator: 'a', named: ['b'], canChange: true }, name)).toMatch(/Only Ann, Ben/)
  })
})
