import { describe, expect, it } from 'vitest'
import { dismissProblem, exceptionKind, formFrom, offlineFormProblem, payloadLines, payloadTotal, revokeProblem, toSettingsBody, type OfflineForm } from './offlineAdmin'

const full: OfflineForm = { enabled: true, maxSaleValue: '500', maxTotalValue: '2000', maxSales: '10', maxSnapshotAgeHours: '48', priceTolerancePct: '', maxClockSkewMinutes: '' }

describe('offlineFormProblem', () => {
  it('accepts a complete form, and an empty one that is switched off', () => {
    expect(offlineFormProblem(full)).toBeNull()
    expect(offlineFormProblem({ ...full, enabled: false, maxSaleValue: '', maxTotalValue: '', maxSales: '', maxSnapshotAgeHours: '' })).toBeNull()
  })
  it('will not switch on until all four limits are set', () => {
    for (const k of ['maxSaleValue', 'maxTotalValue', 'maxSales', 'maxSnapshotAgeHours'] as const) expect(offlineFormProblem({ ...full, [k]: '' })).toMatch(/all four limits/)
  })
  it('refuses nonsense in words', () => {
    expect(offlineFormProblem({ ...full, maxSaleValue: 'abc' })).toMatch(/plain numbers/)
    expect(offlineFormProblem({ ...full, maxSaleValue: '0' })).toMatch(/above zero/)
    expect(offlineFormProblem({ ...full, maxTotalValue: '-5' })).toMatch(/plain numbers/)
    expect(offlineFormProblem({ ...full, maxSales: '2.5' })).toMatch(/whole number/)
    expect(offlineFormProblem({ ...full, maxSnapshotAgeHours: '0' })).toMatch(/at least 1/)
    expect(offlineFormProblem({ ...full, priceTolerancePct: '101' })).toMatch(/between 0 and 100/)
    expect(offlineFormProblem({ ...full, maxClockSkewMinutes: '0' })).toMatch(/at least 1/)
    expect(offlineFormProblem({ ...full, maxSaleValue: '3000' })).toMatch(/more than the whole amount/)
  })
  it('allows a zero price tolerance (exact prices only)', () => { expect(offlineFormProblem({ ...full, priceTolerancePct: '0' })).toBeNull() })
})

describe('form and body', () => {
  it('round-trips and keeps blanks as nothing, not zero', () => {
    const body = toSettingsBody(full)
    expect(body).toEqual({ enabled: true, maxSaleValue: 500, maxTotalValue: 2000, maxSales: 10, maxSnapshotAgeHours: 48, priceTolerancePct: null, maxClockSkewMinutes: null })
    expect(formFrom({ ...body, ready: true })).toEqual(full)
  })
  it('accepts a decimal comma', () => { expect(toSettingsBody({ ...full, maxSaleValue: '99,5' }).maxSaleValue).toBe(99.5) })
})

describe('notes and reasons', () => {
  it('needs a note of 1 to 300 characters to record a decision', () => {
    expect(dismissProblem('  ')).toMatch(/Say what/); expect(dismissProblem('x'.repeat(301))).toMatch(/300/); expect(dismissProblem('x'.repeat(300))).toBeNull()
  })
  it('needs a reason of up to 200 characters to stop a till', () => {
    expect(revokeProblem('')).toMatch(/reason/); expect(revokeProblem('x'.repeat(201))).toMatch(/200/); expect(revokeProblem('Lost')).toBeNull()
  })
})

describe('held sale details', () => {
  it('reads the kept items and totals them', () => {
    const l = payloadLines(JSON.stringify({ items: [{ itemName: 'Mug', qty: 2, unitPrice: 49.9 }, { itemName: 'Cup', qty: 1, unitPrice: 10 }] }))
    expect(l).toHaveLength(2); expect(payloadTotal(l)).toBe(109.8)
  })
  it('gives nothing for a missing, broken or odd payload', () => {
    expect(payloadLines(null)).toEqual([]); expect(payloadLines('{oops')).toEqual([]); expect(payloadLines('{"items":5}')).toEqual([])
    expect(payloadLines(JSON.stringify({ items: [{ itemName: 'x', qty: 'a', unitPrice: 1 }] }))).toEqual([])
  })
  it('says what each kind of row is', () => {
    expect(exceptionKind({ result: 'EXCEPTION', stockNote: null })).toBe('Held, not saved')
    expect(exceptionKind({ result: 'ACCEPTED', stockNote: 'short' })).toBe('Saved, stock was short')
    expect(exceptionKind({ result: 'REJECTED', stockNote: null })).toBe('Refused')
  })
})

import { postProblem } from './offlineAdmin'
describe('postProblem', () => {
  it('needs a note of 1 to 300 characters', () => { expect(postProblem(' ')).toMatch(/Say why/); expect(postProblem('x'.repeat(301))).toMatch(/300/); expect(postProblem('ok')).toBeNull() })
})
