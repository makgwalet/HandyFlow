import { describe, expect, it } from 'vitest'
import { buildPayment, emptyLeg, splitRemaining, type PayInput } from './pay'
import { discountProblem } from './discount'
import { HoldStore } from './hold'
import { MemoryKV } from './queue'
import { movementProblem } from './movement'
import type { CartLine } from './cart'

const base: PayInput = { mode: 'SINGLE', method: 'CASH', tendered: '', ref: '', legs: [], giftCode: '', giftBalance: null }
const line = (a: string, m: 'CASH' | 'CARD' | 'EFT', extra: Partial<ReturnType<typeof emptyLeg>> = {}) => ({ ...emptyLeg(m), amount: a, ...extra })

describe('buildPayment', () => {
  it('single cash gives change, and refuses short or missing cash', () => {
    expect(buildPayment({ ...base, tendered: '200' }, 115, false)).toMatchObject({ change: 85, payment: { paymentMethod: 'CASH', amountTendered: 200 } })
    expect(buildPayment({ ...base, tendered: '100' }, 115, false).error).toMatch(/less than the total/)
    expect(buildPayment(base, 115, false).error).toMatch(/Enter the cash/)
  })
  it('card and EFT take a reference, never a card number', () => {
    expect(buildPayment({ ...base, method: 'CARD', ref: 'AUTH 4821' }, 115, false).payment).toMatchObject({ paymentMethod: 'CARD', paymentRef: 'AUTH 4821' })
    expect(buildPayment({ ...base, method: 'EFT', ref: '' }, 115, false).error).toMatch(/Enter the approval/)
    expect(buildPayment({ ...base, method: 'CARD', ref: '4111 1111 1111 1111' }, 115, false).error).toMatch(/card number/)
  })
  it('an account sale needs a customer', () => {
    expect(buildPayment({ ...base, mode: 'ACCOUNT' }, 115, false).error).toMatch(/customer/)
    expect(buildPayment({ ...base, mode: 'ACCOUNT' }, 115, true).payment).toMatchObject({ paymentMethod: 'ACCOUNT' })
  })
  it('a gift card needs a code and, when its balance is known, enough on it', () => {
    expect(buildPayment({ ...base, mode: 'GIFT_CARD' }, 115, false).error).toMatch(/Enter the gift card/)
    expect(buildPayment({ ...base, mode: 'GIFT_CARD', giftCode: 'GC-AAAA-BBBB-CCCC', giftBalance: 50 }, 115, false).error).toMatch(/less than the total/)
    expect(buildPayment({ ...base, mode: 'GIFT_CARD', giftCode: 'GC-AAAA-BBBB-CCCC', giftBalance: 200 }, 115, false).payment).toMatchObject({ paymentMethod: 'GIFT_CARD', paymentRef: 'GC-AAAA-BBBB-CCCC', amountTendered: null })
  })
  it('a split must have two parts that add up exactly, with change on a cash part', () => {
    const ok = buildPayment({ ...base, mode: 'SPLIT', legs: [line('100', 'CASH', { tendered: '120' }), line('15', 'CARD', { ref: 'A1' })] }, 115, false)
    expect(ok.error).toBeNull(); expect(ok.change).toBe(20); expect(ok.payment?.splitPayments).toHaveLength(2)
    expect(buildPayment({ ...base, mode: 'SPLIT', legs: [line('100', 'CASH')] }, 115, false).error).toMatch(/at least two/)
    expect(buildPayment({ ...base, mode: 'SPLIT', legs: [line('100', 'CASH'), line('10', 'CARD', { ref: 'A1' })] }, 115, false).error).toMatch(/add up to 110.00, not the total 115.00/)
    expect(buildPayment({ ...base, mode: 'SPLIT', legs: [line('100', 'CASH'), line('15', 'CARD')] }, 115, false).error).toMatch(/Part 2/)
    expect(buildPayment({ ...base, mode: 'SPLIT', legs: [line('100', 'CASH', { tendered: '50' }), line('15', 'EFT', { ref: 'E1' })] }, 115, false).error).toMatch(/part 1/i)
  })
  it('works out what is left to cover, never below zero', () => {
    expect(splitRemaining([line('100', 'CASH')], 115)).toBe(15)
    expect(splitRemaining([line('200', 'CASH')], 115)).toBe(0)
    expect(splitRemaining([], 115)).toBe(115)
  })
})

describe('discount', () => {
  it('caps a cashier but not a supervisor, only when price control is on', () => {
    const pc = { enforce: true, maxWithoutOverride: 10 }
    expect(discountProblem(15, pc, false)).toMatch(/supervisor/); expect(discountProblem(15, pc, true)).toBeNull()
    expect(discountProblem(15, { enforce: false, maxWithoutOverride: 10 }, false)).toBeNull()
    expect(discountProblem(101, pc, true)).toMatch(/between 0 and 100/); expect(discountProblem(NaN, pc, true)).toMatch(/between/)
  })
})

describe('held sales', () => {
  const cart: CartLine[] = [{ catalogueItemId: 'c1', itemName: 'Mug', sku: null, barcode: null, qty: 1, unitPrice: 10, discountPct: 0, vatRate: 15 }]
  it('holds, lists and recalls (removing it from the list), and refuses an empty cart', () => {
    const h = new HoldStore(new MemoryKV())
    expect(h.hold({ id: 'a', label: ' ', cart: [], customer: null })).toMatch(/nothing in the cart/)
    expect(h.hold({ id: 'a', label: '', cart, customer: { id: 'x', name: 'Thandi' } })).toBeNull()
    expect(h.list()[0].label).toBe('Sale 1')
    expect(h.recall('a')?.customer?.name).toBe('Thandi'); expect(h.list()).toHaveLength(0); expect(h.recall('a')).toBeNull()
  })
  it('stops at twenty', () => {
    const h = new HoldStore(new MemoryKV())
    for (let i = 0; i < 20; i++) h.hold({ id: 'h' + i, label: '', cart, customer: null })
    expect(h.hold({ id: 'x', label: '', cart, customer: null })).toMatch(/20 sales/)
  })
})

describe('movementProblem', () => {
  it('needs an amount, and a reason for a paid out', () => {
    expect(movementProblem('DROP', '', '')).toMatch(/amount/); expect(movementProblem('DROP', '12.345', '')).toMatch(/amount/)
    expect(movementProblem('PAID_OUT', '50', '  ')).toMatch(/paid out for/); expect(movementProblem('PAID_OUT', '50', 'Milk')).toBeNull(); expect(movementProblem('DROP', '500', '')).toBeNull()
  })
})
