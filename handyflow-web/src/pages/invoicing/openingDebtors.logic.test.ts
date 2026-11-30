import { describe, it, expect } from 'vitest'
import { parseCsv, toRows, readPreview } from './openingDebtors.logic'

describe('opening debtors csv', () => {
  it('handles quotes, doubled quotes and semicolons', () => {
    expect(parseCsv('a,"b, c","d ""e"""\n1,2,3')).toEqual([['a', 'b, c', 'd "e"'], ['1', '2', '3']])
    expect(parseCsv('a;b\n1;2')).toEqual([['a', 'b'], ['1', '2']])
  })
  it('maps columns by name in any order', () => {
    const r = toRows('Amount Outstanding,Customer,Invoice Number,Invoice Date\n"1,234.50",Acme,INV-1,2026-03-31\n')
    expect(r.error).toBeNull()
    expect(r.rows).toEqual([{ line: 2, customer: 'Acme', invoiceNumber: 'INV-1', invoiceDate: '2026-03-31', dueDate: '', amount: '1,234.50' }])
  })
  it('names missing columns and empty files', () => {
    expect(toRows('Customer,Amount\nA,1').error).toContain('invoice number')
    expect(toRows('').error).toBe('The file is empty')
    expect(toRows('Customer,Invoice,Date,Amount\n').error).toContain('no rows')
  })
  it('reads previews defensively', () => {
    expect(readPreview(null)).toBeNull()
    expect(readPreview({ lines: [], problems: 2, total: 5, canImport: false })?.problems).toBe(2)
  })
})
