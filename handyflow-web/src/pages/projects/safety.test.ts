import { describe, expect, it } from 'vitest'
import { INCIDENT_TYPES, involvesPerson, reportableSuggested, typeLabel } from './safety'

describe('safety helpers', () => {
  it('labels every type', () => { INCIDENT_TYPES.forEach(t => expect(typeLabel(t.key)).toBe(t.label)); expect(typeLabel('X')).toBe('X') })
  it('knows which types involve a person', () => { expect(involvesPerson('LOST_TIME')).toBe(true); expect(involvesPerson('DAMAGE')).toBe(false) })
  it('suggests reporting serious injuries only', () => {
    expect(reportableSuggested('FATALITY', 0)).toBe(true); expect(reportableSuggested('LOST_TIME', 2)).toBe(true)
    expect(reportableSuggested('MEDICAL', 3)).toBe(true); expect(reportableSuggested('MEDICAL', 0)).toBe(false); expect(reportableSuggested('NEAR_MISS', 0)).toBe(false)
  })
})

import { PERMIT_TYPES, permitTypeLabel, stateLabel, stateTone } from './safety'
describe('permit helpers', () => {
  it('labels permit types', () => { PERMIT_TYPES.forEach(t => expect(permitTypeLabel(t.key)).toBe(t.label)) })
  it('colours states', () => {
    expect(stateTone('EXPIRED')).toBe('danger'); expect(stateTone('EXPIRING')).toBe('warning'); expect(stateTone('ACTIVE')).toBe('success'); expect(stateTone('???')).toBe('neutral')
    expect(stateLabel('NONE')).toBe('No expiry'); expect(stateLabel('EXPIRING')).toBe('Expiring')
  })
})
