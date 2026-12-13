import { describe, it, expect } from 'vitest'
import { limitText, percentUsed, restrictionConsequence } from './planUsage'

describe('plan usage wording', () => {
  it('words a limit and no limit', () => {
    expect(limitText({ limit: 5, used: 3, label: 'active projects' })).toBe('3 of 5 active projects')
    expect(limitText({ limit: null, used: 9, label: 'internal users' })).toBe('9 internal users, no limit')
  })
  it('gives a bar that never passes 100', () => {
    expect(percentUsed(3, 5)).toBe(60)
    expect(percentUsed(9, 5)).toBe(100)
    expect(percentUsed(2, null)).toBe(0)
    expect(percentUsed(2, 0)).toBe(0)
  })
  it('explains both sides of the restriction choice', () => {
    expect(restrictionConsequence(true)).toContain('only see projects they have been added to')
    expect(restrictionConsequence(false)).toContain('see every project')
  })
})

import { toggleDay } from './planUsage'
describe('working days toggle', () => {
  it('adds and removes in week order', () => {
    expect(toggleDay('MON,TUE', 'SAT')).toBe('MON,TUE,SAT')
    expect(toggleDay('MON,TUE,SAT', 'TUE')).toBe('MON,SAT')
    expect(toggleDay('FRI', 'MON')).toBe('MON,FRI')
  })
})
