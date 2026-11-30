import { describe, it, expect } from "vitest"
import { canOfferVoid, voidReasonError, voidWarning, voidedBanner } from "./voidInvoice.logic"

describe("void invoice rules", () => {
  it("offers void for an untouched draft, issued or overdue invoice", () => {
    for (const status of ["DRAFT", "ISSUED", "OVERDUE"]) expect(canOfferVoid({ status, amountPaid: 0, creditedAmount: 0 })).toBe(true)
    expect(canOfferVoid({ status: "ISSUED" })).toBe(true)
  })
  it("does not offer it once paid, credited, written off or already void", () => {
    for (const status of ["PAID", "PARTIALLY_PAID", "WRITTEN_OFF", "CANCELLED"]) expect(canOfferVoid({ status })).toBe(false)
    expect(canOfferVoid({ status: "ISSUED", amountPaid: 10 })).toBe(false)
    expect(canOfferVoid({ status: "OVERDUE", creditedAmount: 10 })).toBe(false)
  })
  it("needs a real reason", () => {
    expect(voidReasonError("")).toBeTruthy()
    expect(voidReasonError(" a ")).toBeTruthy()
    expect(voidReasonError("Wrong customer")).toBeNull()
    expect(voidReasonError("x".repeat(501))).toBeTruthy()
  })
  it("tells the user a draft posts nothing and an issued one reverses the ledger", () => {
    expect(voidWarning("DRAFT")).toMatch(/Nothing is posted/)
    expect(voidWarning("ISSUED")).toMatch(/reversed/)
  })
  it("shows when and why a voided invoice was voided", () => {
    const fmt = (d: string) => d.slice(0, 10)
    expect(voidedBanner({ status: "CANCELLED", voidedAt: "2026-11-29T10:00:00Z", voidReason: "Wrong customer" }, fmt)).toBe("This invoice was voided on 2026-11-29: Wrong customer")
    expect(voidedBanner({ status: "CANCELLED" }, fmt)).toBe("This invoice was voided.")
    expect(voidedBanner({ status: "ISSUED", voidReason: "x" }, fmt)).toBeNull()
  })
})
