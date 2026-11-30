import { describe, it, expect } from 'vitest'
import { csvCell, toCsv } from './csv'
import { debtorsCsv, fetchAllPages, receiptsCsv, salesCsv, EXPORT_MAX_PAGES } from './exports.logic'

describe('csv cells', () => {
  it('quotes commas, quotes and line breaks', () => {
    expect(csvCell('a,b')).toBe('"a,b"'); expect(csvCell('say "hi"')).toBe('"say ""hi"""'); expect(csvCell('a\nb')).toBe('"a\nb"'); expect(csvCell('plain')).toBe('plain')
  })
  it('makes cells that look like formulas safe', () => {
    expect(csvCell('=SUM(A1)')).toBe("'=SUM(A1)"); expect(csvCell('@cmd')).toBe("'@cmd"); expect(csvCell('+1')).toBe("'+1"); expect(csvCell('-x')).toBe("'-x")
  })
  it('writes numbers plainly, negatives included, and blanks for nothing', () => {
    expect(csvCell(-12.5)).toBe('-12.5'); expect(csvCell(1.005 * 100)).toBe('100.5'); expect(csvCell(null)).toBe(''); expect(csvCell(undefined)).toBe(''); expect(csvCell(NaN)).toBe('')
  })
  it('joins rows with CRLF and ends with one', () => { expect(toCsv(['a', 'b'], [[1, 'x']])).toBe('a,b\r\n1,x\r\n') })
})

describe('report csv', () => {
  const names = { c1: 'Acme, Mining' }
  it('debtors: a row per customer and a total row', () => {
    const csv = debtorsCsv({ asAt: '2026-11-30', rows: [{ customerId: 'c1', walkinName: null, invoices: 2, current: 100, d30: 50, d60: 0, d90: 0, d90p: 0, total: 150 }],
      totals: { customers: 1, invoices: 2, current: 100, d30: 50, d60: 0, d90: 0, d90p: 0, total: 150, overdue: 50 } }, names).split('\r\n')
    expect(csv[0]).toBe('Customer,Open invoices,Not yet due,1 to 30 days,31 to 60 days,61 to 90 days,Over 90 days,Late,Owed')
    expect(csv[1]).toBe('"Acme, Mining",2,100,50,0,0,0,50,150')
    expect(csv[2]).toBe('All customers,2,100,50,0,0,0,50,150')
  })
  it('sales: months are named and credits net off', () => {
    const csv = salesCsv({ from: 'a', to: 'b', groupBy: 'MONTH', lines: [{ key: '2026-11', invoices: 4, invoiced: 1000, invoicedVat: 150, creditNotes: 1, credited: 100, creditedVat: 15 }],
      totals: { invoices: 4, invoiced: 1000, invoicedVat: 150, creditNotes: 1, credited: 100, creditedVat: 15, net: 900, netVat: 135, netTotal: 1035 } }, {}).split('\r\n')
    expect(csv[1]).toBe('November 2026,4,1000,1,100,900,135')
    expect(csv[2]).toBe('Total,4,1000,1,100,900,135')
  })
  it('receipts: names, kind and method in words', () => {
    const csv = receiptsCsv([{ id: 'r', receiptNumber: 'RC-1', customerId: null, kind: 'PAYMENT', amount: 10, allocated: 4, unused: 6, receivedOn: '2026-11-01', method: 'EFT', reference: '=bad' }], {}).split('\r\n')
    expect(csv[1]).toBe("RC-1,Walk-in client,Payment,EFT,'=bad,2026-11-01,10,4,6")
  })
})

describe('fetchAllPages', () => {
  it('reads pages until it has everything', async () => {
    const pages = [[1, 2], [3, 4], [5]]
    const r = await fetchAllPages(async p => ({ rows: pages[p] ?? [], total: 5 }))
    expect(r).toEqual({ rows: [1, 2, 3, 4, 5], truncated: false })
  })
  it('stops at the cap and says it did', async () => {
    let calls = 0
    const r = await fetchAllPages(async () => { calls++; return { rows: [1], total: 1_000_000 } })
    expect(calls).toBe(EXPORT_MAX_PAGES); expect(r.truncated).toBe(true)
  })
  it('stops on an empty page', async () => {
    const r = await fetchAllPages(async () => ({ rows: [], total: 10 }))
    expect(r.rows).toEqual([]); expect(r.truncated).toBe(true)
  })
})
