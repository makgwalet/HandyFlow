import { describe, it, expect } from 'vitest'
import { importFileAllowed, IMPORT_FILE_PROBLEM } from './import.logic'

describe('importFileAllowed', () => {
  it('takes csv and xlsx in any letter case', () => {
    expect(importFileAllowed('customers.csv')).toBe(true)
    expect(importFileAllowed('Customers.XLSX')).toBe(true)
  })
  it('refuses the old .xls, other files and no name', () => {
    expect(importFileAllowed('old.xls')).toBe(false)
    expect(importFileAllowed('notes.txt')).toBe(false)
    expect(importFileAllowed('csv')).toBe(false)
    expect(importFileAllowed('')).toBe(false)
    expect(importFileAllowed(null)).toBe(false)
  })
  it('says what is allowed', () => {
    expect(IMPORT_FILE_PROBLEM).toContain('.xlsx')
  })
})

import { errorReportCsv, reportCell } from './import.logic'

describe('errorReportCsv', () => {
  it('writes a header and one line per skipped row', () => {
    const csv = errorReportCsv([{ row: 3, name: 'Tau Mining', reason: 'Invalid email' }, { row: 9, name: '', reason: 'Name is required' }])
    expect(csv.split('\r\n')).toEqual(['Row,Name,Reason skipped', '3,Tau Mining,Invalid email', '9,,Name is required'])
  })
  it('quotes commas, quotes and line breaks', () => {
    expect(reportCell('a, b')).toBe('"a, b"')
    expect(reportCell('say "hi"')).toBe('"say ""hi"""')
    expect(reportCell('one\ntwo')).toBe('"one\ntwo"')
  })
  it('defuses cells that start like a formula', () => {
    expect(reportCell('=SUM(A1)')).toBe("'=SUM(A1)")
    expect(reportCell('+27 82 000 1111')).toBe("'+27 82 000 1111")
    expect(reportCell('@cmd')).toBe("'@cmd")
  })
  it('gives only a header when nothing was skipped', () => {
    expect(errorReportCsv([])).toBe('Row,Name,Reason skipped')
  })
})

import { templateCsv, TEMPLATE_COLUMNS } from './import.logic'

describe('templateCsv', () => {
  const lines = templateCsv().split('\r\n')
  it('has a header with lead source and tags, which the importer reads', () => {
    expect(lines[0].split(',')).toEqual(TEMPLATE_COLUMNS)
    expect(TEMPLATE_COLUMNS).toContain('leadSource')
    expect(TEMPLATE_COLUMNS).toContain('tags')
  })
  it('has three example rows, each as wide as the header', () => {
    expect(lines.length).toBe(4)
    for (const l of lines.slice(1)) expect(l.split(',').length).toBe(TEMPLATE_COLUMNS.length)
  })
  it('uses lead sources the server knows', () => {
    const known = ['WEBSITE', 'REFERRAL', 'WALK_IN', 'PHONE', 'EMAIL', 'SOCIAL_MEDIA', 'ADVERT', 'EVENT', 'PARTNER', 'OTHER']
    const i = TEMPLATE_COLUMNS.indexOf('leadSource')
    for (const l of lines.slice(1)) { const v = l.split(',')[i]; if (v) expect(known).toContain(v) }
  })
  it('keeps a phone number that starts with + as typed', () => {
    expect(lines[1]).toContain(',+27112345678,')
  })
})
