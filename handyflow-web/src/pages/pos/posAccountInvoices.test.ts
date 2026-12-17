import { describe, it, expect } from "vitest"
import { canRetry, rowNote, stateText } from "./posAccountInvoices"

describe("account invoice helpers", () => {
  it("names each state in plain words, and a missing state as no attempt", () => {
    expect(stateText(null)).toBe("No invoice made")
    expect(stateText("FAILED")).toBe("Failed, can be retried")
    expect(stateText("NOT_LINKED")).toBe("Made but not linked")
    expect(stateText("CLAIMED")).toBe("Being made")
  })

  it("never offers a retry where an invoice already exists, or there is no customer", () => {
    expect(canRetry({ state: null, customerId: "c" })).toBe(true)
    expect(canRetry({ state: "FAILED", customerId: "c" })).toBe(true)
    expect(canRetry({ state: "NOT_LINKED", customerId: "c" })).toBe(false)
    expect(canRetry({ state: "CREATED", customerId: "c" })).toBe(false)
    expect(canRetry({ state: null, customerId: null })).toBe(false)
  })

  it("tells the manager not to make another when the invoice exists but is not linked", () => {
    expect(rowNote({ state: "NOT_LINKED", customerId: "c", invoiceNumber: "INV-9", note: null })).toMatch(/INV-9.*Do not make another/)
    expect(rowNote({ state: null, customerId: null, invoiceNumber: null, note: null })).toMatch(/no customer/)
    expect(rowNote({ state: "FAILED", customerId: "c", invoiceNumber: null, note: "Customer unknown" })).toBe("Customer unknown")
  })
})
