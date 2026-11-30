import { describe, it, expect } from 'vitest'
import { fileError, readAttachments, readFields, readValues, sizeLabel, valueError, valuesError, valuesPayload, type CustomField } from './documentExtras.logic'

const f = (o: Partial<CustomField> = {}): CustomField => ({ id: 'f1', appliesTo: 'INVOICE', label: 'Cost centre', type: 'TEXT', required: false, print: false, sortOrder: 0, active: true, ...o })

describe('document extras', () => {
  it('reads defensively', () => {
    expect(readFields(null)).toEqual([])
    expect(readFields([f(), { id: 1 }])).toHaveLength(1)
    expect(readValues({ fields: [f()], values: { f1: 'x', f2: 3 } })).toEqual({ fields: [f()], values: { f1: 'x' } })
    expect(readValues(undefined)).toEqual({ fields: [], values: {} })
    expect(readAttachments([{ id: 'a', fileName: 'x.pdf', sizeBytes: 5 }, null])).toHaveLength(1)
  })
  it('checks a value against its type', () => {
    expect(valueError(f({ type: 'NUMBER' }), '12.5')).toBeNull()
    expect(valueError(f({ type: 'NUMBER' }), '12,5')).not.toBeNull()
    expect(valueError(f({ type: 'DATE' }), '2026-03-31')).toBeNull()
    expect(valueError(f({ type: 'DATE' }), '2026-13-01')).not.toBeNull()
    expect(valueError(f(), '')).toBeNull()
    expect(valueError(f(), 'x'.repeat(201))).not.toBeNull()
  })
  it('wants required fields', () => {
    expect(valuesError([f({ required: true })], {})).toContain('required')
    expect(valuesError([f({ required: true })], { f1: ' 44 ' })).toBeNull()
  })
  it('sends only what has a value', () => {
    expect(valuesPayload([f(), f({ id: 'f2' })], { f1: ' 44 ', f2: ' ' })).toEqual({ f1: '44' })
  })
  it('checks a file', () => {
    expect(fileError({ name: 'a.pdf', size: 100 }, 0)).toBeNull()
    expect(fileError({ name: 'a.exe', size: 100 }, 0)).not.toBeNull()
    expect(fileError({ name: 'a.pdf', size: 0 }, 0)).not.toBeNull()
    expect(fileError({ name: 'a.pdf', size: 11 * 1024 * 1024 }, 0)).toContain('10 MB')
    expect(fileError({ name: 'a.pdf', size: 5 }, 10)).toContain('at most 10')
    expect(sizeLabel(2048)).toBe('2 KB')
  })
})
