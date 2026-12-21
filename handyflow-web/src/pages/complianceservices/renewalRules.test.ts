import { describe, it, expect } from 'vitest'
import { escalationProblem, toPercent, raiseSummary, runSummary, renewalLine } from './renewalRules'

describe('renewalRules', () => {
  it('accepts a blank or sensible increase and refuses the rest', () => {
    expect(escalationProblem('')).toBeNull()
    expect(escalationProblem('7.5')).toBeNull()
    expect(escalationProblem('7,5')).toBeNull()
    expect(escalationProblem('100')).toBeNull()
    expect(escalationProblem('-1')).toMatch(/less than zero/)
    expect(escalationProblem('101')).toMatch(/more than 100/)
    expect(escalationProblem('abc')).toMatch(/number/)
  })

  it('turns the typed text into a number, blank being zero', () => {
    expect(toPercent('')).toBe(0)
    expect(toPercent(' 6,5 ')).toBe(6.5)
  })

  it('words what the raise-all button did', () => {
    expect(raiseSummary({ raised: 0, failed: 0, problems: [] })).toBe('Nothing was due.')
    expect(raiseSummary({ raised: 1, failed: 0, problems: [] })).toMatch(/^1 draft invoice was raised/)
    expect(raiseSummary({ raised: 3, failed: 2, problems: [] })).toMatch(/3 draft invoices were raised.*2 bills need attention/)
    expect(raiseSummary({ raised: 0, failed: 1, problems: [] })).toMatch(/No invoices were raised.*1 bill needs attention/)
  })

  it('words what the overnight run did on demand', () => {
    expect(runSummary({ agreements: 4, renewed: 1, billsMade: 7, failed: 0 })).toBe('4 active agreements checked, 1 renewed, 7 new bills made.')
    expect(runSummary({ agreements: 1, renewed: 0, billsMade: 1, failed: 1 })).toBe('1 active agreement checked, 0 renewed, 1 new bill made, 1 could not be done.')
  })

  it('says nothing about renewals on an agreement that never renews, and words the rest', () => {
    expect(renewalLine(false, 0, null, 0)).toBeNull()
    expect(renewalLine(true, 0, null, 7.5)).toBe('Not renewed yet; 7.5% added at each renewal')
    expect(renewalLine(true, 2, '2029-02-28', 0)).toBe('Renewed 2 times, last on 2029-02-28; no increase at renewal')
  })
})
