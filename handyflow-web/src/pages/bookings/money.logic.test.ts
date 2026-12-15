import { describe, expect, it } from "vitest"
import { failureText, feeValue, invoiceDone, moneyState } from "./money.logic"

describe("money state", () => {
  it("hides money until the booking is finished", () => {
    for (const s of ["PENDING", "CONFIRMED", "IN_PROGRESS", "CANCELLED"]) expect(moneyState({ status: s, customerId: "c", price: 100 })).toBe("hidden")
  })
  it("asks for a customer first", () => {
    expect(moneyState({ status: "COMPLETED", customerId: null, price: 100 })).toBe("needsCustomer")
    expect(moneyState({ status: "NO_SHOW", price: 100 })).toBe("needsCustomer")
  })
  it("is ready when completed with a customer and a price", () => {
    expect(moneyState({ status: "COMPLETED", customerId: "c", price: 100 })).toBe("ready")
  })
  it("has nothing to invoice without a price", () => {
    expect(moneyState({ status: "COMPLETED", customerId: "c", price: 0 })).toBe("noPrice")
  })
  it("asks for a fee on a no-show", () => {
    expect(moneyState({ status: "NO_SHOW", customerId: "c", price: 100 })).toBe("needsFee")
  })
  it("shows invoiced once there is an invoice, whatever else", () => {
    expect(moneyState({ status: "COMPLETED", customerId: null, invoiceId: "i", price: 0 })).toBe("invoiced")
  })
})

describe("fee box", () => {
  it("reads amounts", () => {
    expect(feeValue("150")).toEqual({ value: 150 })
    expect(feeValue(" 150,50 ")).toEqual({ value: 150.5 })
  })
  it("refuses bad ones", () => {
    expect(feeValue("")).toHaveProperty("error")
    expect(feeValue("abc")).toHaveProperty("error")
    expect(feeValue("1.234")).toHaveProperty("error")
    expect(feeValue("0")).toHaveProperty("error")
    expect(feeValue("-5")).toHaveProperty("error")
    expect(feeValue("2000000")).toHaveProperty("error")
  })
})

describe("wording", () => {
  it("says what happened", () => { expect(invoiceDone("INV-00042")).toContain("INV-00042") })
  it("uses the server's message", () => {
    expect(failureText({ response: { data: { message: "Link this booking to a customer first." } } }, "x")).toBe("Link this booking to a customer first.")
    expect(failureText(new Error("x"), "Could not.")).toBe("Could not.")
  })
})
