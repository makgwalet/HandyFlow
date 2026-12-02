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

import { validateCalendar, toggleDay, dueLabel, type BusinessCalendar } from './desk.logic'

const cal: BusinessCalendar = { timeZone: 'Africa/Johannesburg', workStart: '08:00', workEnd: '17:00', workDays: ['MON', 'TUE'], useBusinessHours: true, holidays: [] }

describe('business calendar', () => {
  it('accepts a good calendar', () => { expect(validateCalendar(cal)).toBeNull() })

  it('rejects what the server rejects', () => {
    expect(validateCalendar({ ...cal, timeZone: ' ' })).toMatch(/time zone/i)
    expect(validateCalendar({ ...cal, workStart: '8am' })).toMatch(/08:00/)
    expect(validateCalendar({ ...cal, workStart: '17:00', workEnd: '08:00' })).toMatch(/end after/)
    expect(validateCalendar({ ...cal, workDays: [] })).toMatch(/working day/)
    expect(validateCalendar({ ...cal, holidays: [{ date: '', name: 'X' }] })).toMatch(/date/)
    expect(validateCalendar({ ...cal, holidays: [{ date: '2026-12-25', name: ' ' }] })).toMatch(/name/)
    expect(validateCalendar({ ...cal, holidays: [{ date: '2026-12-25', name: 'A' }, { date: '2026-12-25', name: 'B' }] })).toMatch(/twice/)
  })

  it('toggles days in week order', () => {
    expect(toggleDay(['MON', 'WED'], 'TUE')).toEqual(['MON', 'TUE', 'WED'])
    expect(toggleDay(['MON', 'WED'], 'MON')).toEqual(['WED'])
  })

  it('words the time left', () => {
    const now = new Date('2026-12-02T10:00:00Z').getTime()
    expect(dueLabel(null, now)).toBe('—')
    expect(dueLabel('2026-12-02T12:00:00Z', now)).toBe('2h left')
    expect(dueLabel('2026-12-02T07:00:00Z', now)).toBe('3h overdue')
    expect(dueLabel('2026-12-05T10:00:00Z', now)).toBe('3d left')
  })
})

import { validateRules, eventLabel, complianceLabel } from './desk.logic'

describe('sla warnings', () => {
  it('validates rules like the server', () => {
    expect(validateRules([])).toBeNull()
    expect(validateRules([{ clock: 'RESOLUTION', percent: 80, notifyTarget: 'ADMIN' }])).toBeNull()
    expect(validateRules([{ clock: 'RESOLUTION', percent: 0, notifyTarget: 'ADMIN' }])).toMatch(/1 to 99/)
    expect(validateRules([{ clock: 'RESOLUTION', percent: 100, notifyTarget: 'ADMIN' }])).toMatch(/1 to 99/)
    expect(validateRules([{ clock: 'RESOLUTION', percent: 50.5, notifyTarget: 'ADMIN' }])).toMatch(/whole number/)
    expect(validateRules([{ clock: 'RESOLUTION', percent: 80, notifyTarget: 'ADMIN' }, { clock: 'RESOLUTION', percent: 80, notifyTarget: 'ASSIGNEE' }])).toMatch(/already has/)
    expect(validateRules(Array.from({ length: 11 }, (_, i) => ({ clock: 'RESOLUTION', percent: i + 1, notifyTarget: 'ADMIN' })))).toMatch(/at most 10/)
  })

  it('words history entries', () => {
    expect(eventLabel({ clock: 'RESOLUTION', kind: 'WARNING', percent: 80, at: '' })).toBe('Warning: 80% of resolution time used')
    expect(eventLabel({ clock: 'FIRST_RESPONSE', kind: 'BREACH', percent: 100, at: '' })).toBe('Missed the first response deadline')
  })

  it('words compliance', () => {
    expect(complianceLabel(null)).toBe('—')
    expect(complianceLabel(undefined)).toBe('—')
    expect(complianceLabel(93.5)).toBe('93.5%')
    expect(complianceLabel(0)).toBe('0%')
  })
})
