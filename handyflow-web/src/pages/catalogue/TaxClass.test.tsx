import { describe, it, expect } from "vitest"
import { EMPTY_ITEM_FORM, itemBody, itemProblems, taxClassOfForm, taxText, withTaxClass } from "./catalogue.logic"

const base = { ...EMPTY_ITEM_FORM, name: "Cement", unit: "each", defaultPrice: "10" }

describe("tax class on the item form", () => {
  it("starts as standard with no fixed percentage", () => {
    expect(taxClassOfForm(EMPTY_ITEM_FORM)).toBe("STANDARD")
    expect(itemBody(base, { canWriteCost: false, creating: true }).vatRate).toBeUndefined()
    expect(itemProblems(base, false).vatRate).toBeUndefined()
  })
  it("zero-rated sends 0 and exempt sends 0 with the exempt flag", () => {
    const z = withTaxClass(base, "ZERO_RATED")
    expect(taxClassOfForm(z)).toBe("ZERO_RATED")
    expect(itemBody(z, { canWriteCost: false }).vatRate).toBe(0)
    const e = withTaxClass(base, "EXEMPT")
    expect(taxClassOfForm(e)).toBe("EXEMPT")
    expect(itemBody(e, { canWriteCost: false })).toMatchObject({ vatRate: 0, vatExempt: true })
  })
  it("going back to standard clears the rate so the company's rate applies", () => {
    expect(withTaxClass(withTaxClass(base, "ZERO_RATED"), "STANDARD")).toMatchObject({ vatRate: "", vatExempt: false })
  })
  it("an old item with an odd rate reads as standard and keeps resending its rate until changed", () => {
    const old = { ...base, vatRate: "14" }
    expect(taxClassOfForm(old)).toBe("STANDARD")
    expect(itemBody(old, { canWriteCost: false }).vatRate).toBe(14)
  })
  it("still refuses a rate outside 0 to 100", () => {
    expect(itemProblems({ ...base, vatRate: "150" }, false).vatRate).toBeTruthy()
  })
  it("words the list column", () => {
    expect(taxText({ vatRate: 15, vatExempt: false })).toBe("15%")
    expect(taxText({ vatRate: 0, vatExempt: false })).toBe("0% (zero-rated)")
    expect(taxText({ vatRate: 0, vatExempt: true })).toBe("Exempt")
  })
})
