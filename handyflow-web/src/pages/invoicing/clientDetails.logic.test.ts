import { describe, it, expect } from 'vitest'
import { canEditDetails, detailsError, detailsPayload, readClientDetails, vatNumberError } from './clientDetails.logic'

describe('client details', () => {
  it('checks VAT numbers', () => {
    expect(vatNumberError('')).toBeNull()
    expect(vatNumberError('4123 456 789')).toBeNull()
    expect(vatNumberError('5123456789')).not.toBeNull()
    expect(vatNumberError('412')).not.toBeNull()
  })
  it('limits the address', () => {
    expect(detailsError('x'.repeat(501), '')).toContain('500')
    expect(detailsError('12 Main Road', '4123456789')).toBeNull()
  })
  it('builds the payload', () => {
    expect(detailsPayload(' 12 Main Road ', '4123 456 789')).toEqual({ address: '12 Main Road', vatNumber: '4123456789' })
  })
  it('only walk-in, not cancelled', () => {
    expect(canEditDetails(null, 'ISSUED')).toBe(true)
    expect(canEditDetails('c1', 'ISSUED')).toBe(false)
    expect(canEditDetails(null, 'CANCELLED')).toBe(false)
  })
  it('reads defensively', () => {
    expect(readClientDetails([])).toBeNull()
    expect(readClientDetails({ walkin: true, name: 'A', address: null, vatNumber: null })).toEqual({ walkin: true, name: 'A', address: '', vatNumber: '' })
  })
})
