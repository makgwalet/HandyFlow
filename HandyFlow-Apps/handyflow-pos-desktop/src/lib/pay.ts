import { changeDue } from './cart'
import { parseAmount, round2, toCents } from './money'
import { referenceProblem } from './payment'

export type Mode = 'SINGLE' | 'SPLIT' | 'ACCOUNT' | 'GIFT_CARD'
export type LegMethod = 'CASH' | 'CARD' | 'EFT'

export interface LegInput { method: LegMethod; amount: string; tendered: string; ref: string }
export interface PayInput {
  mode: Mode
  method: LegMethod
  tendered: string
  ref: string
  legs: LegInput[]
  giftCode: string
  /** The card's balance when it has been checked, else null (the server decides). */
  giftBalance: number | null
}

export const emptyLeg = (method: LegMethod = 'CASH'): LegInput => ({ method, amount: '', tendered: '', ref: '' })

export interface Payment {
  paymentMethod: string
  amountTendered: number | null
  paymentRef: string | null
  splitPayments?: { paymentMethod: string; amount: number; amountTendered: number | null; paymentRef: string | null }[]
}

export interface Built { error: string | null; payment: Payment | null; change: number | null }
const fail = (error: string): Built => ({ error, payment: null, change: null })

/**
 * Turns what the cashier entered into the payment part of the sale, or says what is wrong. The server checks everything again.
 * Card and EFT take a reference only (never a card number). An account sale needs a linked customer. A gift card must cover the whole sale
 * (paying part by card is not on this till yet).
 */
export function buildPayment(p: PayInput, total: number, hasCustomer: boolean): Built {
  if (p.mode === 'ACCOUNT') {
    if (!hasCustomer) return fail('Choose the customer to put this sale on their account')
    return { error: null, payment: { paymentMethod: 'ACCOUNT', amountTendered: null, paymentRef: null }, change: null }
  }
  if (p.mode === 'GIFT_CARD') {
    const code = p.giftCode.trim()
    if (!code) return fail('Enter the gift card code')
    if (p.giftBalance != null && p.giftBalance < total) return fail(`The card holds ${p.giftBalance.toFixed(2)}, less than the total. Paying part by card is not on this till yet`)
    return { error: null, payment: { paymentMethod: 'GIFT_CARD', amountTendered: null, paymentRef: code }, change: null }
  }
  if (p.mode === 'SINGLE') {
    if (p.method === 'CASH') {
      const t = parseAmount(p.tendered)
      if (t == null) return fail('Enter the cash handed over, for example 200.00')
      const change = changeDue(total, t)
      if (change == null) return fail('The cash handed over is less than the total')
      return { error: null, payment: { paymentMethod: 'CASH', amountTendered: t, paymentRef: null }, change }
    }
    const rp = referenceProblem(p.ref, true)
    if (rp) return fail(rp)
    return { error: null, payment: { paymentMethod: p.method, amountTendered: null, paymentRef: p.ref.trim() }, change: null }
  }
  // SPLIT
  if (p.legs.length < 2) return fail('A split payment needs at least two parts')
  let sum = 0, change = 0
  const legs: NonNullable<Payment['splitPayments']> = []
  for (const [i, l] of p.legs.entries()) {
    const n = i + 1
    const amount = parseAmount(l.amount)
    if (amount == null || amount <= 0) return fail(`Enter the amount for part ${n}`)
    sum += toCents(amount)
    if (l.method === 'CASH') {
      const t = l.tendered.trim() ? parseAmount(l.tendered) : amount
      if (t == null || t < amount) return fail(`The cash handed over for part ${n} is less than its amount`)
      change += toCents(t - amount)
      legs.push({ paymentMethod: 'CASH', amount, amountTendered: t, paymentRef: null })
    } else {
      const rp = referenceProblem(l.ref, true)
      if (rp) return fail(`Part ${n}: ${rp}`)
      legs.push({ paymentMethod: l.method, amount, amountTendered: null, paymentRef: l.ref.trim() })
    }
  }
  if (sum !== toCents(total)) return fail(`The parts add up to ${(sum / 100).toFixed(2)}, not the total ${round2(total).toFixed(2)}`)
  return { error: null, payment: { paymentMethod: 'SPLIT', amountTendered: null, paymentRef: null, splitPayments: legs }, change: change / 100 }
}

/** What is still to be covered by the split parts entered so far (never below zero). */
export function splitRemaining(legs: LegInput[], total: number): number {
  const paid = legs.reduce((a, l) => a + toCents(parseAmount(l.amount) ?? 0), 0)
  return Math.max(0, toCents(total) - paid) / 100
}
