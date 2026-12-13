import { describe, expect, it } from 'vitest'
import { fillForType, typeLabel } from './obligationTypes'

describe('obligation types', () => {
  it('reads types in plain words', () => {
    expect(typeLabel('PRICE_REVIEW')).toBe('Price review')
    expect(typeLabel('PAYMENT')).toBe('Payment')
  })
  it('suggests a yearly repeat and a title for a price review, only where nothing was chosen', () => {
    expect(fillForType('PRICE_REVIEW', { title: '', recurrence: 'NONE' })).toEqual({ title: 'Annual price review', recurrence: 'ANNUALLY' })
    expect(fillForType('PRICE_REVIEW', { title: 'CPI step-up', recurrence: 'QUARTERLY' })).toEqual({})
    expect(fillForType('PAYMENT', { title: '', recurrence: 'NONE' })).toEqual({})
  })
})
