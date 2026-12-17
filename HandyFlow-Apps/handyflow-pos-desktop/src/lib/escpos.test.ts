import { describe, expect, it } from 'vitest'
import { asciiBytes, drawerKick, drawerOnly, slipBytes } from './escpos'
import { slipHtml, slipLines, twoCol, type SlipData } from './slip'

const slip: SlipData = { businessName: 'Corner Shop', address: '1 Main Rd', phone: '011 555 0100', vatNumber: null, number: 'POS-000042', offline: false,
  at: new Date(2026, 11, 17, 13, 5), cashier: 'Ann', lines: [{ name: 'Mug <blue>', qty: 2, unitPrice: 115, lineTotal: 230 }],
  subtotal: 200, vat: 30, total: 230, method: 'CASH', tendered: 250, change: 20 }

describe('escpos', () => {
  it('folds accents and replaces anything unprintable', () => {
    expect(String.fromCharCode(...asciiBytes('Café — 5'))).toBe('Cafe - 5')
    expect(asciiBytes('€')).toEqual([0x3f])
  })
  it('puts the drawer pulse before the lines only when asked, and always ends with a cut', () => {
    const on = slipBytes(['hello'], { openDrawer: true }), off = slipBytes(['hello'], { openDrawer: false })
    expect(on.slice(2, 7)).toEqual(drawerKick(0)); expect(off.slice(2, 4)).not.toEqual([0x1b, 0x70])
    expect(on.slice(-4)).toEqual([0x1d, 0x56, 0x42, 0x03])
  })
  it('opens the drawer alone for a no-sale', () => { expect(drawerOnly(1)).toEqual([0x1b, 0x40, 0x1b, 0x70, 1, 0x32, 0x32]) })
})

describe('slip', () => {
  it('lays out a cash sale in 42 columns with the total and change', () => {
    const lines = slipLines(slip, 80)
    expect(lines[0]).toBe('# Corner Shop')
    expect(lines.every((l) => l.length <= 44)).toBe(true)
    expect(lines.some((l) => l.startsWith('TOTAL') && l.endsWith('R 230.00'))).toBe(true)
    expect(lines.some((l) => l.startsWith('Change') && l.endsWith('R 20.00'))).toBe(true)
    expect(lines.join('\n')).not.toMatch(/VAT no/)
  })
  it('fits a 58 mm roll and marks an offline sale and a reprint', () => {
    const lines = slipLines({ ...slip, offline: true, reprint: true, vatNumber: '4123456789' }, 58)
    expect(lines.every((l) => l.length <= 34)).toBe(true)
    expect(lines.join('\n')).toMatch(/OFFLINE SALE/); expect(lines.join('\n')).toMatch(/REPRINT/); expect(lines.join('\n')).toMatch(/VAT no. 4123456789/)
  })
  it('never cuts the amount to fit the name', () => { expect(twoCol('A very long item name indeed', 'R 1.00', 20)).toMatch(/R 1\.00$/) })
  it('escapes markup in the printable page', () => {
    const html = slipHtml(slip)
    expect(html).toContain('Mug &lt;blue&gt;'); expect(html).not.toContain('<blue>')
  })
})
