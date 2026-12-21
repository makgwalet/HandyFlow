import { describe, it, expect } from 'vitest'
import { monthLabel, changeText } from './usageRules'

describe('usageRules', () => {
  it('words the month', () => {
    expect(monthLabel('2027-02')).toBe('February 2027')
    expect(monthLabel('2027-12')).toBe('December 2027')
    expect(monthLabel('bad')).toBe('bad')
  })
  it('says how clients moved against the month before', () => {
    expect(changeText(45, undefined)).toBe('')
    expect(changeText(45, 45)).toBe('no change')
    expect(changeText(48, 45)).toBe('up 3')
    expect(changeText(40, 45)).toBe('down 5')
  })
})
