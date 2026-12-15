import { describe, expect, it } from 'vitest'
import { addDays, billingSummary, clientFormError, clientPayload, hasBillingTerms, localDate, monthPeriod, parseExtraLines, parseMoney, canCredit, creditFormError, canVoid, canUseCredit, mostCreditUsable, creditOnAccountNote } from './bookingAgency.logic'

const form = { tradingName: ' Acme ', businessType: '', contactName: '', contactEmail: '', contactPhone: '', notes: '', retainer: '' }

describe('booking agency dates', () => {
  it('uses the local calendar, never the day before', () => {
    expect(localDate(new Date(2026, 11, 1, 0, 30))).toBe('2026-12-01')
  })
  it('December 2026 runs 1 to 31 December and is labelled December', () => {
    const p = monthPeriod(new Date(2026, 11, 13, 10, 0))
    expect(p.periodStart).toBe('2026-12-01')
    expect(p.periodEnd).toBe('2026-12-31')
    expect(p.label).toContain('2026')
    expect(p.invoiceDate).toBe('2026-12-13')
    expect(p.dueDate).toBe('2027-01-12')
  })
  it('adds days across a month end', () => {
    expect(localDate(addDays(new Date(2026, 0, 31), 1))).toBe('2026-02-01')
  })
})

describe('client form', () => {
  it('needs a trading name and a sensible email and retainer', () => {
    expect(clientFormError({ ...form, tradingName: ' ' })).toBe('Trading name is required')
    expect(clientFormError({ ...form, contactEmail: 'nope' })).not.toBeNull()
    expect(clientFormError({ ...form, retainer: '-5' })).not.toBeNull()
    expect(clientFormError({ ...form, retainer: '1 500,50', contactEmail: 'a@b.co.za' })).toBeNull()
  })
  it('needs a contact email when bookings need approval', () => {
    expect(clientFormError({ ...form, approval: true, contactEmail: '' })).toMatch(/contact email/i)
    expect(clientFormError({ ...form, approval: true, contactEmail: 'a@b.co.za' })).toBeNull()
    expect(clientFormError({ ...form, approval: false, contactEmail: '' })).toBeNull()
  })
  it('sends the retainer only when typed', () => {
    expect(clientPayload(form).monthlyRetainerAmount).toBeUndefined()
    expect(clientPayload({ ...form, retainer: '1 500,50' }).monthlyRetainerAmount).toBe(1500.5)
    expect(clientPayload(form).tradingName).toBe('Acme')
  })
})

describe('hybrid billing', () => {
  const money = (n: number) => `R${n}`
  it('checks the included bookings and the extra fee', () => {
    expect(clientFormError({ ...form, included: '1.5' })).not.toBeNull()
    expect(clientFormError({ ...form, included: '-1' })).not.toBeNull()
    expect(clientFormError({ ...form, extraFee: 'x' })).not.toBeNull()
    expect(clientFormError({ ...form, extraFee: '-2' })).not.toBeNull()
    expect(clientFormError({ ...form, included: '100', extraFee: '12,50' })).toBeNull()
  })
  it('sends them only when typed', () => {
    expect(clientPayload(form).includedBookings).toBeUndefined()
    expect(clientPayload(form).extraBookingFee).toBeUndefined()
    const p = clientPayload({ ...form, included: '100', extraFee: '12,50' })
    expect(p.includedBookings).toBe(100)
    expect(p.extraBookingFee).toBe(12.5)
    expect(clientPayload({ ...form, extraFee: '0' }).extraBookingFee).toBe(0)
  })
  it('knows when a client has something to bill', () => {
    expect(hasBillingTerms({ monthlyRetainerAmount: null })).toBe(false)
    expect(hasBillingTerms({ monthlyRetainerAmount: 0, extraBookingFee: 0 })).toBe(false)
    expect(hasBillingTerms({ monthlyRetainerAmount: 2500 })).toBe(true)
    expect(hasBillingTerms({ monthlyRetainerAmount: null, extraBookingFee: 5 })).toBe(true)
  })
  it('says in one sentence how the client is billed', () => {
    expect(billingSummary({ monthlyRetainerAmount: null }, money)).toBeNull()
    expect(billingSummary({ monthlyRetainerAmount: 2500 }, money)).toBe('Monthly retainer R2500, excluding VAT.')
    expect(billingSummary({ monthlyRetainerAmount: 2500, includedBookings: 100, extraBookingFee: 12.5 }, money)).toBe('Monthly retainer R2500. 100 bookings included, then R12.5 each, excluding VAT.')
    expect(billingSummary({ monthlyRetainerAmount: null, extraBookingFee: 10 }, money)).toBe('R10 per booking, excluding VAT.')
    expect(billingSummary({ monthlyRetainerAmount: 100, includedBookings: 1, extraBookingFee: 5 }, money)).toContain('1 booking included')
  })
  it('reads extra lines and skips blank rows', () => {
    const r = parseExtraLines([{ description: 'Setup fee', quantity: '1', unitPrice: '500' }, { description: '', quantity: '', unitPrice: '' }, { description: 'Discount', quantity: '1', unitPrice: '-1 200,50' }])
    expect(r.error).toBeNull()
    expect(r.lines).toEqual([{ description: 'Setup fee', quantity: 1, unitPrice: 500 }, { description: 'Discount', quantity: 1, unitPrice: -1200.5 }])
  })
  it('explains what is wrong with an extra line', () => {
    expect(parseExtraLines([{ description: '', quantity: '1', unitPrice: '5' }]).error).toMatch(/description/)
    expect(parseExtraLines([{ description: 'x', quantity: '0', unitPrice: '5' }]).error).toMatch(/quantity/)
    expect(parseExtraLines([{ description: 'x', quantity: '1', unitPrice: '' }]).error).toMatch(/price/)
    expect(parseExtraLines([{ description: 'x', quantity: '1', unitPrice: 'abc' }]).error).toMatch(/price/)
    expect(parseExtraLines(Array.from({ length: 21 }, () => ({ description: 'x', quantity: '1', unitPrice: '1' }))).error).toMatch(/20/)
  })
})

describe('credit notes', () => {
  it('reads money with spaces and a decimal comma', () => {
    expect(parseMoney('1 150,50')).toBe(1150.5)
    expect(parseMoney('')).toBeNaN()
    expect(parseMoney('abc')).toBeNaN()
  })
  it('only a sent invoice that still owes something can be credited', () => {
    expect(canCredit({ status: 'SENT', balance: 10 })).toBe(true)
    expect(canCredit({ status: 'OVERDUE', balance: 10 })).toBe(true)
    expect(canCredit({ status: 'PARTIAL', balance: 10 })).toBe(true)
    expect(canCredit({ status: 'DRAFT', balance: 10 })).toBe(false)
    expect(canCredit({ status: 'PAID', balance: 0 })).toBe(false)
    expect(canCredit({ status: 'VOID', balance: 10 })).toBe(false)
    expect(canCredit({ status: 'CREDITED', balance: 0 })).toBe(false)
    expect(canCredit({ status: 'SENT', balance: 0 })).toBe(false)
  })
  it('a paid invoice can be credited while some of it has not been credited yet', () => {
    expect(canCredit({ status: 'PAID', balance: 0, creditable: 400 })).toBe(true)
    expect(canCredit({ status: 'PAID', balance: 0, creditable: 0 })).toBe(false)
    expect(canCredit({ status: 'CREDITED', balance: 0, creditable: 0 })).toBe(false)
    expect(canCredit({ status: 'DRAFT', balance: 0, creditable: 400 })).toBe(false)
    expect(canCredit({ status: 'SENT', balance: 100, creditable: 400 })).toBe(true)
  })
  it('credit on account can be used only on an invoice that is still owed', () => {
    expect(canUseCredit({ status: 'SENT', balance: 100 }, 40)).toBe(true)
    expect(canUseCredit({ status: 'OVERDUE', balance: 100 }, 40)).toBe(true)
    expect(canUseCredit({ status: 'SENT', balance: 100 }, 0)).toBe(false)
    expect(canUseCredit({ status: 'PAID', balance: 0 }, 40)).toBe(false)
    expect(canUseCredit({ status: 'DRAFT', balance: 100 }, 40)).toBe(false)
    expect(mostCreditUsable(100, 40)).toBe(40)
    expect(mostCreditUsable(25.5, 40)).toBe(25.5)
    expect(mostCreditUsable(100, 0)).toBe(0)
  })
  it('says in words when a credit on a paid invoice becomes credit on account', () => {
    expect(creditOnAccountNote(100, 0)).toMatch(/R 100\.00 of this was already paid/)
    expect(creditOnAccountNote(100, 60)).toMatch(/R 40\.00/)
    expect(creditOnAccountNote(50, 60)).toBe('')
  })
  it('checks the amount and the reason the way the server does', () => {
    expect(creditFormError('', 'Because', 100)).toMatch(/amount/)
    expect(creditFormError('0', 'Because', 100)).toMatch(/amount/)
    expect(creditFormError('10.005', 'Because', 100)).toMatch(/two decimals/)
    expect(creditFormError('100,01', 'Because', 100)).toMatch(/more than what has not been credited yet/)
    expect(creditFormError('50', ' a ', 100)).toMatch(/why/)
    expect(creditFormError('50', 'x'.repeat(501), 100)).toMatch(/500/)
    expect(creditFormError('100', 'Service was down', 100)).toBeNull()
    expect(creditFormError('33,33', 'Goodwill', 100)).toBeNull()
  })
  it('a credited or part-credited invoice cannot be voided', () => {
    expect(canVoid({ status: 'SENT', amountPaid: 0 })).toBe(true)
    expect(canVoid({ status: 'SENT', amountPaid: 0, amountCredited: 0 })).toBe(true)
    expect(canVoid({ status: 'SENT', amountPaid: 0, amountCredited: 50 })).toBe(false)
    expect(canVoid({ status: 'CREDITED', amountPaid: 0, amountCredited: 100 })).toBe(false)
    expect(canVoid({ status: 'SENT', amountPaid: 10 })).toBe(false)
    expect(canVoid({ status: 'VOID', amountPaid: 0 })).toBe(false)
  })
})

describe('customer self-service switch', () => {
  it('sends the switch only when the form has one', () => {
    expect(clientPayload(form).customerSelfService).toBeUndefined()
    expect(clientPayload({ ...form, selfService: false }).customerSelfService).toBe(false)
    expect(clientPayload({ ...form, selfService: true }).customerSelfService).toBe(true)
  })
})

describe('reminder switch', () => {
  it('sends the switch only when the form has one', () => {
    expect(clientPayload(form).customerReminders).toBeUndefined()
    expect(clientPayload({ ...form, reminders: false }).customerReminders).toBe(false)
    expect(clientPayload({ ...form, reminders: true }).customerReminders).toBe(true)
    expect(clientPayload({ ...form, approval: true }).requiresApproval).toBe(true)
    expect(clientPayload({ ...form, approval: false }).requiresApproval).toBe(false)
    expect('requiresApproval' in clientPayload(form)).toBe(false)
  })
})

describe('billing for contacts handled', () => {
  const money = (n: number) => `R${n}`
  it('counts contact fees as billing terms', () => {
    expect(hasBillingTerms({ monthlyRetainerAmount: null, interactionFee: 5 })).toBe(true)
    expect(hasBillingTerms({ monthlyRetainerAmount: null, minuteFee: 2 })).toBe(true)
    expect(hasBillingTerms({ monthlyRetainerAmount: null, interactionFee: 0, minuteFee: 0 })).toBe(false)
  })
  it('describes them in one sentence', () => {
    expect(billingSummary({ monthlyRetainerAmount: 2500, includedInteractions: 200, interactionFee: 8.5, minuteFee: 2 }, money))
      .toBe('Monthly retainer R2500. 200 contacts included, then R8.5 each. R2 per minute handled, excluding VAT.')
    expect(billingSummary({ monthlyRetainerAmount: null, interactionFee: 10 }, money)).toBe('R10 per contact handled, excluding VAT.')
    expect(billingSummary({ monthlyRetainerAmount: null, includedInteractions: 1, interactionFee: 3 }, money)).toBe('1 contact included, then R3 each, excluding VAT.')
  })
  it('checks the three fields and sends them by name', () => {
    const base = { tradingName: 'Glow', businessType: '', contactName: '', contactEmail: '', contactPhone: '', notes: '', retainer: '' }
    expect(clientFormError({ ...base, includedContacts: '2.5' })).toMatch(/Included contacts/)
    expect(clientFormError({ ...base, contactFee: '-1' })).toMatch(/fee per extra contact/)
    expect(clientFormError({ ...base, minuteFee: 'abc' })).toMatch(/fee per minute/)
    expect(clientFormError({ ...base, includedContacts: '200', contactFee: '8,50', minuteFee: '2' })).toBeNull()
    expect(clientPayload({ ...base, includedContacts: '200', contactFee: '8,50', minuteFee: '2' })).toMatchObject({ includedInteractions: 200, interactionFee: 8.5, minuteFee: 2 })
    expect(clientPayload({ ...base, includedContacts: ' ', contactFee: '', minuteFee: '' })).not.toHaveProperty('interactionFee')
  })
})

describe('number we answer for', () => {
  const base = { tradingName: 'Glow', businessType: '', contactName: '', contactEmail: '', contactPhone: '', notes: '', retainer: '' }
  it('is sent trimmed, and sent empty to clear it', () => {
    expect(clientPayload({ ...base, answeringNumber: ' 011 555 0100 ' })).toMatchObject({ answeringNumber: '011 555 0100' })
    expect(clientPayload({ ...base, answeringNumber: '' })).toMatchObject({ answeringNumber: '' })
    expect(clientPayload(base)).not.toHaveProperty('answeringNumber')
  })
})
