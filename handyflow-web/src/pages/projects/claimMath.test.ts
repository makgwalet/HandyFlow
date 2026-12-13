import { describe, it, expect } from 'vitest'
import { liveTotals, lineProblems } from './claimMath'

describe('claim maths', () => {
  it('takes retention off the gross and asks for the change in net', () => {
    expect(liveTotals([{ cumulative: 40000 }, { cumulative: 10000 }], 10, 0)).toEqual({ gross: 50000, retention: 5000, net: 45000, due: 45000 })
    expect(liveTotals([{ cumulative: 70000 }, { cumulative: 10000 }], 10, 45000)).toEqual({ gross: 80000, retention: 8000, net: 72000, due: 27000 })
  })
  it('rounds to cents and treats blanks as zero', () => {
    expect(liveTotals([{ cumulative: 333.33 }], 5, 0).retention).toBe(16.67)
    expect(liveTotals([{ cumulative: NaN }], 5, 0).gross).toBe(0)
  })
  it('flags amounts the server would refuse', () => {
    const row = (n: number, prev: number, cum: number) => ({ contractLineId: 'x' + n, lineNumber: n, description: '', contractAmount: 1000, previousCumulative: prev, cumulative: cum })
    expect(lineProblems([row(1, 0, 500), row(2, 0, 1000)])).toEqual([])
    expect(lineProblems([row(1, 0, 1500), row(2, 600, 500), row(3, 0, -1)]).length).toBe(3)
  })
})
