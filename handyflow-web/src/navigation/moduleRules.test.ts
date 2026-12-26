import { describe, expect, it } from 'vitest'
import { ALWAYS_ON, FREE_CORE, isModuleOn, normaliseModuleKey } from './moduleRules'

const rows = [
  { moduleKey: 'accounting', accessible: true },
  { moduleKey: 'Security', accessible: true },
  { moduleKey: 'hr', accessible: false },
]

describe('moduleRules', () => {
  it('turns a paid module on only when the API lists it as accessible', () => {
    expect(isModuleOn('accounting', rows)).toBe(true)
    expect(isModuleOn('hr', rows)).toBe(false)
    expect(isModuleOn('contracting', rows)).toBe(false)
  })

  it('compares keys without case or spaces', () => {
    expect(isModuleOn(' SECURITY ', rows)).toBe(true)
    expect(normaliseModuleKey('  Fuel ')).toBe('fuel')
  })

  it('always has free core, Invoicing included (M1)', () => {
    for (const k of FREE_CORE) expect(isModuleOn(k, [])).toBe(true)
    expect(FREE_CORE).toContain('invoicing')
  })

  it('always has shared services and the M5 platform services', () => {
    for (const k of ['approvals', 'documents', 'webhooks', 'bank-accounts', 'ap', 'projects', 'auditor']) {
      expect(ALWAYS_ON).toContain(k)
      expect(isModuleOn(k, [])).toBe(true)
    }
  })

  it('treats Accountant as a paid module: on only when the tenant has it', () => {
    expect(ALWAYS_ON).not.toContain('accountant')
    expect(isModuleOn('accountant', [])).toBe(false)
    expect(isModuleOn('accountant', [{ moduleKey: 'accountant', accessible: false }])).toBe(false)
    expect(isModuleOn('accountant', [{ moduleKey: 'accountant', accessible: true }])).toBe(true)
    expect(isModuleOn('ACCOUNTANT ', [{ moduleKey: 'accountant', accessible: true }])).toBe(true)
  })

  it('treats a blank or missing key as off', () => {
    expect(isModuleOn('', rows)).toBe(false)
    expect(isModuleOn(null, rows)).toBe(false)
    expect(isModuleOn(undefined, rows)).toBe(false)
  })
})
