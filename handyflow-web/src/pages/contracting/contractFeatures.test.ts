import { describe, expect, it } from 'vitest'
import { hiddenWorkspaceTabs, monthLabel, offFeatures, usageRows } from './contractFeatures'

describe('contract features', () => {
  it('lists only what is switched off, and nothing when unknown', () => {
    expect(offFeatures(undefined)).toEqual([])
    expect(offFeatures({ RISK: true, CLAUSES: false, AUTHORITY: false })).toEqual(['AUTHORITY', 'CLAUSES'])
  })
  it('hides the negotiation tab only when negotiation is off', () => {
    expect(hiddenWorkspaceTabs(['RISK'])).toEqual([])
    expect(hiddenWorkspaceTabs(['NEGOTIATION'])).toEqual(['negotiation'])
  })
  it('turns usage into rows, newest month first, missing counts as 0', () => {
    const rows = usageRows({ '2026-11-01': { SIGNATURES: 4 }, '2026-12-01': { CONTRACTS_CREATED: 3, SIGNATURES: 2, OTP_SMS: 5 } })
    expect(rows.map(r => r.month)).toEqual(['2026-12-01', '2026-11-01'])
    expect(rows[0].label).toBe('December 2026')
    expect(rows[0].values).toEqual([3, 0, 2, 5, 0])
    expect(rows[1].values).toEqual([0, 0, 4, 0, 0])
    expect(usageRows(null)).toEqual([])
  })
  it('keeps a bad month text as it is', () => { expect(monthLabel('soon')).toBe('soon') })
})
