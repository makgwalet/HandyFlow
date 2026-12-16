import { describe, it, expect } from "vitest"
import { estimateReturned, exchangeHint, exchangeBody, exchangeBlock, type ExchangeForm } from "./posExchange"

const items = [{ id: "a", qty: 2, lineTotal: 230 }, { id: "b", qty: 1, lineTotal: 50 }]
const cart = [{ catalogueItemId: "c1", qty: 1, unitPrice: 200, discountPct: 0 }]
const form = (over: Partial<ExchangeForm> = {}): ExchangeForm => ({
  items, qtyById: { a: "1", b: "0" }, damagedById: {}, reason: "Wrong size", reasonCode: "", cart,
  differenceMethod: "CARD", tendered: "", paymentRef: "", ...over,
})

describe("estimateReturned", () => {
  it("scales the line total by the quantity coming back", () => {
    expect(estimateReturned(items, { a: "1", b: "0" })).toBe(115)
    expect(estimateReturned(items, {})).toBe(280)
  })
  it("never counts more than was sold and copes with nothing", () => {
    expect(estimateReturned(items, { a: "9", b: "0" })).toBe(230)
    expect(estimateReturned(undefined, {})).toBe(0)
  })
})

describe("exchangeHint", () => {
  it("tells even, dearer and cheaper apart", () => {
    expect(exchangeHint(115, 115)).toEqual({ kind: "EVEN", difference: 0 })
    expect(exchangeHint(115, 230)).toEqual({ kind: "CUSTOMER_PAYS", difference: 115 })
    expect(exchangeHint(230, 115)).toEqual({ kind: "NEW_IS_LOWER", difference: 115 })
  })
})

describe("exchangeBody", () => {
  it("sends payment fields only when the customer pays", () => {
    const even = exchangeBody(form(), { kind: "EVEN", difference: 0 })
    expect(even.differenceMethod).toBeUndefined()
    const card = exchangeBody(form({ paymentRef: "AUTH-1" }), { kind: "CUSTOMER_PAYS", difference: 115 })
    expect(card).toMatchObject({ differenceMethod: "CARD", paymentRef: "AUTH-1" })
    expect(card.amountTendered).toBeUndefined()
    const cash = exchangeBody(form({ differenceMethod: "CASH", tendered: "200", paymentRef: "x" }), { kind: "CUSTOMER_PAYS", difference: 115 })
    expect(cash).toMatchObject({ differenceMethod: "CASH", amountTendered: 200 })
    expect(cash.paymentRef).toBeUndefined()
  })
  it("builds return lines like a refund (damaged ticks included) and new lines from the cart", () => {
    const b = exchangeBody(form({ damagedById: { a: true } }), { kind: "EVEN", difference: 0 })
    expect(b.returnItems[0]).toEqual({ transactionItemId: "a", qtyReturned: 1, disposition: "DAMAGED" })
    expect(b.newItems).toEqual([{ catalogueItemId: "c1", qty: 1, unitPrice: 200, discountPct: 0 }])
  })
})

describe("exchangeBlock", () => {
  it("explains each reason to wait", () => {
    const pays = { kind: "CUSTOMER_PAYS" as const, difference: 115 }
    expect(exchangeBlock(form({ cart: [] }), pays)).toMatch(/cart/)
    expect(exchangeBlock(form({ reason: " " }), pays)).toMatch(/reason/)
    expect(exchangeBlock(form(), { kind: "NEW_IS_LOWER", difference: 50 })).toMatch(/R50.00 less/)
    expect(exchangeBlock(form({ differenceMethod: "CASH", tendered: "100" }), pays)).toMatch(/R115.00/)
    expect(exchangeBlock(form({ differenceMethod: "CASH", tendered: "120" }), pays)).toBeNull()
    expect(exchangeBlock(form(), pays)).toBeNull()
  })
})
