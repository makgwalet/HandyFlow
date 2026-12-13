import { describe, it, expect } from 'vitest'
import { bannerCounts } from './bannerCounts'

describe('bannerCounts', () => {
  it('reads the dashboard totals, not a page of contracts', () => {
    const r = bannerCounts({ statusCounts: { SIGNED: 412, SENT: 9, DRAFT: 31 }, totalContracts: 460, activeValue: '1250000.50' })
    expect(r).toEqual({ signed: 412, pending: 9, drafts: 31, activeValue: 1250000.5, total: 460 })
  })
  it('is all zero before the data arrives', () => {
    expect(bannerCounts(undefined)).toEqual({ signed: 0, pending: 0, drafts: 0, activeValue: 0, total: 0 })
  })
})
