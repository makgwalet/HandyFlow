import { describe, it, expect } from 'vitest'
import { cleanCode, codeError, exampleNumber, nameError, readBranches, usable } from './branches.logic'
import { toPayload, emptyForm, DEFAULT_TREATMENT } from './document.logic'

describe('branches', () => {
  it('checks the code and name', () => {
    expect(cleanCode(' jhb ')).toBe('JHB')
    expect(codeError('jhb')).toBeNull()
    expect(codeError('')).not.toBeNull()
    expect(codeError('J-B')).not.toBeNull()
    expect(codeError('TOOLONG1')).not.toBeNull()
    expect(nameError(' ')).not.toBeNull()
    expect(nameError('Johannesburg')).toBeNull()
  })
  it('reads defensively and keeps only active ones to pick', () => {
    expect(readBranches(null)).toEqual([])
    const b = readBranches([{ id: '1', code: 'JHB', name: 'Joburg', active: true, userIds: ['u'] }, { id: '2', code: 'CPT', name: 'Cape', active: false }, { nope: 1 }])
    expect(b).toHaveLength(2)
    expect(usable(b).map(x => x.code)).toEqual(['JHB'])
  })
  it('shows an example number', () => {
    expect(exampleNumber('ZETA', 'jhb')).toBe('ZETA-JHB-INV-00001')
  })
  it('sends the branch only when one is picked', () => {
    const f = { ...emptyForm(), clientType: 'walkin' as const, walkinName: 'W', title: 'T' }
    expect(toPayload({ ...f, branchId: 'b1' } as any, DEFAULT_TREATMENT).branchId).toBe('b1')
    expect(toPayload({ ...f, branchId: '' } as any, DEFAULT_TREATMENT).branchId).toBeUndefined()
  })
})
