import { describe, it, expect } from "vitest"
import { makeCustomItem, saleLines, parseSaleDiscount, newLeg, legsRemaining, splitProblem, legsBody, holdSale, listHeld, resumeHeld, dropHeld, isCustom, type CartLine } from "./posCart"
import { priceCartBody } from "./posPriceCart"

const mem = () => { const m = new Map<string, string>(); return { getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, v) } } }
const line = (id: string, q = 1): CartLine => ({ catalogueItemId: id, itemName: id, unitPrice: 10, qty: q, discountPct: 0 })

describe("custom item", () => {
  it("needs a name and a price above zero", () => {
    expect(makeCustomItem("", "10", "STANDARD")).toBeNull()
    expect(makeCustomItem("Bag", "0", "STANDARD")).toBeNull()
    expect(makeCustomItem("Bag", "abc", "STANDARD")).toBeNull()
    const c = makeCustomItem(" Bag ", "12.345", "EXEMPT")!
    expect(c.itemName).toBe("Bag"); expect(c.unitPrice).toBe(12.35); expect(isCustom(c)).toBe(true); expect(c.taxClass).toBe("EXEMPT")
  })
  it("two custom items never share a key", () => {
    expect(makeCustomItem("Ab", "1", "")!.catalogueItemId).not.toBe(makeCustomItem("Ab", "1", "")!.catalogueItemId)
  })
  it("goes to the server without a catalogue id but with its name and tax class", () => {
    const c = makeCustomItem("Bag", "5", "ZERO_RATED")!
    const [a, b] = saleLines([c, line("11111111-1111-1111-1111-111111111111")])
    expect(a.catalogueItemId).toBeUndefined(); expect(a.itemName).toBe("Bag"); expect(a).toMatchObject({ taxClass: "ZERO_RATED" })
    expect(b.catalogueItemId).toBe("11111111-1111-1111-1111-111111111111"); expect("taxClass" in b).toBe(false)
    expect(priceCartBody([c]).items[0]).toMatchObject({ catalogueItemId: null, taxClass: "ZERO_RATED" })
  })
})

describe("sale discount", () => {
  it("is 0 to 100, empty means none", () => {
    expect(parseSaleDiscount("")).toBe(0); expect(parseSaleDiscount("12.5")).toBe(12.5)
    expect(Number.isNaN(parseSaleDiscount("-1"))).toBe(true); expect(Number.isNaN(parseSaleDiscount("101"))).toBe(true); expect(Number.isNaN(parseSaleDiscount("x"))).toBe(true)
  })
  it("is sent to the price call only when there is one", () => {
    expect(priceCartBody([line("a")], 10)).toMatchObject({ transactionDiscountPct: 10 })
    expect("transactionDiscountPct" in priceCartBody([line("a")], 0)).toBe(false)
  })
})

describe("split payment", () => {
  const leg = (m: string, a: string, t = "", ref = "") => ({ ...newLeg(m, a), tendered: t, ref })
  it("needs two parts that add up to the total, to the cent", () => {
    expect(splitProblem(100, [leg("CASH", "100")])).toMatch(/at least two/)
    expect(splitProblem(100, [leg("CASH", "60"), leg("CARD", "30")])).toMatch(/R10.00 is still/)
    expect(splitProblem(100, [leg("CASH", "60"), leg("CARD", "50")])).toMatch(/R10.00 more/)
    expect(splitProblem(100.1, [leg("CASH", "60.05"), leg("CARD", "40.05")])).toBeNull()
  })
  it("refuses zero, negative and unknown parts", () => {
    expect(splitProblem(100, [leg("CASH", "-900"), leg("CARD", "1000")])).toMatch(/above zero/)
    expect(splitProblem(100, [leg("CASH", "0"), leg("CARD", "100")])).toMatch(/above zero/)
    expect(splitProblem(100, [leg("VOUCHER", "50"), leg("CARD", "50")])).toMatch(/how each part/)
    expect(splitProblem(100, [leg("CASH", "50", "40"), leg("CARD", "50")])).toMatch(/less than/)
  })
  it("builds the server body: cash keeps what was handed over, others keep the reference", () => {
    expect(legsBody([leg("CASH", "60", "100"), leg("EFT", "40", "", " R1 ")])).toEqual([
      { paymentMethod: "CASH", amount: 60, amountTendered: 100, paymentRef: null },
      { paymentMethod: "EFT", amount: 40, amountTendered: null, paymentRef: "R1" },
    ])
  })
  it("shows what is left", () => { expect(legsRemaining(100, [leg("CASH", "33.33")])).toBe(66.67) })
})

describe("held sales", () => {
  it("parks, lists newest first, resumes once and forgets", () => {
    const s = mem()
    expect(holdSale([], "x", s)).toBeNull()
    const a = holdSale([line("a")], "Ann", s, new Date("2026-12-20T10:00:00Z"))!
    const b = holdSale([line("b", 2)], "", s, new Date("2026-12-20T10:05:00Z"))!
    expect(listHeld(s).map((h) => h.id)).toEqual([b.id, a.id])
    expect(resumeHeld(a.id, s)!.customer).toBe("Ann")
    expect(resumeHeld(a.id, s)).toBeNull()
    dropHeld(b.id, s)
    expect(listHeld(s)).toEqual([])
  })
  it("survives a broken store", () => {
    const bad = { getItem: () => "{not json", setItem: () => { throw new Error("full") } }
    expect(listHeld(bad)).toEqual([])
    expect(() => holdSale([line("a")], "", bad)).not.toThrow()
    expect(listHeld(null)).toEqual([])
  })
  it("keeps at most twenty", () => {
    const s = mem()
    for (let i = 0; i < 25; i++) holdSale([line("a")], String(i), s)
    expect(listHeld(s).length).toBe(20)
  })
})
