import { describe, it, expect } from 'vitest'
import { matrixPriority, needsOverrideReason, validateClassification, portalSubmitUrl, typeLabel, levelLabel } from './desk.logic'

const grid = [
  { impact: 'HIGH', urgency: 'HIGH', priority: 'URGENT' },
  { impact: 'LOW', urgency: 'LOW', priority: 'LOW' },
]

describe('desk logic', () => {
  it('reads the grid', () => {
    expect(matrixPriority(grid, 'HIGH', 'HIGH')).toBe('URGENT')
    expect(matrixPriority(grid, 'HIGH', '')).toBeNull()
    expect(matrixPriority(undefined, 'HIGH', 'HIGH')).toBeNull()
    expect(matrixPriority(grid, 'MEDIUM', 'MEDIUM')).toBeNull()
  })

  it('asks for a reason only when the chosen priority differs from the grid', () => {
    expect(needsOverrideReason('URGENT', 'URGENT')).toBe(false)
    expect(needsOverrideReason('URGENT', 'LOW')).toBe(true)
    expect(needsOverrideReason(null, 'LOW')).toBe(false)
  })

  it('validates classification like the server', () => {
    expect(validateClassification('HIGH', '', null, 'NORMAL', '')).toMatch(/both impact and urgency/)
    expect(validateClassification('HIGH', 'HIGH', 'URGENT', 'LOW', ' ')).toMatch(/reason/)
    expect(validateClassification('HIGH', 'HIGH', 'URGENT', 'LOW', 'Customer agreed')).toBeNull()
    expect(validateClassification('', '', null, 'NORMAL', '')).toBeNull()
  })

  it('builds the portal address', () => {
    expect(portalSubmitUrl('https://app.example.com/', 'acme')).toBe('https://app.example.com/support/new/acme')
    expect(portalSubmitUrl('https://x', null)).toBeNull()
    expect(portalSubmitUrl('https://x', '  ')).toBeNull()
    expect(portalSubmitUrl('https://x', 'a b')).toBe('https://x/support/new/a%20b')
  })

  it('labels', () => {
    expect(typeLabel('VENDOR_QUERY')).toBe('Vendor query')
    expect(typeLabel(null)).toBe('—')
    expect(levelLabel('MEDIUM')).toBe('Medium')
  })
})
