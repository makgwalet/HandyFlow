import { describe, expect, it } from "vitest"
import { storeCreditNote, storeCreditOffered } from "./posStoreCredit"

describe("storeCreditOffered", () => {
  it("needs cards on, a card-paid sale and a customer", () => {
    expect(storeCreditOffered({ paymentMethod: "VOUCHER", customerId: "c1" }, true)).toBe(true)
    expect(storeCreditOffered({ paymentMethod: "VOUCHER", customerId: "c1" }, false)).toBe(false)
    expect(storeCreditOffered({ paymentMethod: "CASH", customerId: "c1" }, true)).toBe(false)
    expect(storeCreditOffered({ paymentMethod: "VOUCHER", customerId: null }, true)).toBe(false)
    expect(storeCreditOffered(null, true)).toBe(false)
  })
  it("says who must issue it", () => {
    expect(storeCreditNote(true, "R-1")).toMatch(/Issue the credit now/)
    expect(storeCreditNote(false, "R-1")).toMatch(/right to issue/)
  })
})
