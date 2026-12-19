import { describe, it, expect } from "vitest"
import { canRetry, rowNote, stateText } from "./posAccountInvoices.logic"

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

import { statusSummary, invoiceStatusText, type AccountInvoiceStatus } from "./posAccountInvoices.logic"
describe("statusSummary", () => {
  const m = (n: number) => `R${n.toFixed(2)}`
  const base: AccountInvoiceStatus = { saleId: "s", transactionNumber: "T1", state: "CREATED", invoiceNumber: "INV-7", invoiceStatus: "ISSUED",
    invoiceTotal: 23, paid: 10, credited: 3, owing: 10, note: null }
  it("shows number, status and what is owed", () => {
    expect(statusSummary(base, m)).toBe("Invoice INV-7 · Issued · R10.00 still owed")
    expect(statusSummary({ ...base, owing: 0, invoiceStatus: "PAID" }, m)).toBe("Invoice INV-7 · Paid · nothing owed")
  })
  it("falls back to the note, or to the sale's own state, when Invoicing was not read", () => {
    expect(statusSummary({ ...base, invoiceStatus: null, owing: null, note: "Invoicing could not be read just now. Try again." }, m)).toMatch(/INV-7\. Invoicing could not be read/)
    expect(statusSummary({ ...base, invoiceStatus: null, owing: null, invoiceNumber: null, state: null }, m)).toBe("No invoice made")
  })
  it("passes an unknown status through", () => { expect(invoiceStatusText("ON_HOLD")).toBe("ON_HOLD") })
})
