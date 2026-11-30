import { describe, it, expect } from 'vitest'
import { cleanNotes, isNumberingRows, notesProblem, numberingChanged, numberingProblem, previewNumber, typeCodeProblem, type NumberingRow } from './docSettings.logic'

const row: NumberingRow = { documentType: 'INVOICE', label: 'Invoices', tenantCode: 'FPS', typeCode: 'INV', prefixOverride: null, padding: 5, includeYear: false, lastUsed: 41, next: 42, preview: 'FPS-INV-00042' }

describe('document settings logic', () => {
  it('cleans notes', () => { expect(cleanNotes('  a\r\nb\r ')).toBe('a\nb') })
  it('limits notes', () => { expect(notesProblem('Notes', 'x'.repeat(2000))).toBeNull(); expect(notesProblem('Notes', 'x'.repeat(2001))).toMatch(/at most 2000/) })
  it('checks the code', () => { expect(typeCodeProblem('inv')).toBeNull(); expect(typeCodeProblem('IN-V')).not.toBeNull(); expect(typeCodeProblem('')).not.toBeNull(); expect(typeCodeProblem('TOOLONG')).not.toBeNull() })
  it('writes numbers the way the server does', () => {
    expect(previewNumber(row, 'inv', 5, false, 42, 2026)).toBe('FPS-INV-00042')
    expect(previewNumber(row, 'INV', 6, true, 42, 2026)).toBe('FPS-INV-2026-000042')
    expect(previewNumber({ tenantCode: 'FPS', prefixOverride: 'ACME' }, 'INV', 5, false, 7, 2026)).toBe('ACME-00007')
    expect(previewNumber({ tenantCode: null, prefixOverride: null }, 'INV', 5, false, 1, 2026)).toBe('CODE-INV-00001')
  })
  it('only lets the next number go up', () => {
    expect(numberingProblem(row, 'INV', 5, 42)).toBeNull()
    expect(numberingProblem(row, 'INV', 5, 500)).toBeNull()
    expect(numberingProblem(row, 'INV', 5, 41)).toMatch(/cannot go back below 42/)
    expect(numberingProblem(row, 'INV', 5, 100000)).toMatch(/more digits/)
    expect(numberingProblem(row, 'INV', 6, 100000)).toBeNull()
    expect(numberingProblem(row, 'INV', 2, 42)).toMatch(/between 3 and 10/)
    expect(numberingProblem(row, 'INV', 5, 42.5)).toMatch(/whole number/)
    expect(numberingProblem(row, 'X-', 5, 42)).toMatch(/1 to 6/)
  })
  it('knows when something changed', () => {
    expect(numberingChanged(row, 'inv', 5, false, 42)).toBe(false)
    expect(numberingChanged(row, 'TAX', 5, false, 42)).toBe(true)
    expect(numberingChanged(row, 'INV', 5, true, 42)).toBe(true)
    expect(numberingChanged(row, 'INV', 5, false, 50)).toBe(true)
  })
  it('only accepts a list of series', () => { expect(isNumberingRows([row])).toBe(true); expect(isNumberingRows({})).toBe(false); expect(isNumberingRows([{}])).toBe(false) })
})
