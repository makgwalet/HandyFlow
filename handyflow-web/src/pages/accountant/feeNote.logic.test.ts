import { describe, it, expect } from "vitest"
import { canPay, canCancel, canWriteOff, paymentProblem, pickDefaultBank } from "./feeNote.logic"

const base = { amount: "100", balance: 100, date: "2026-12-05", invoiceDate: "2026-12-01", today: "2026-12-08", bankRequired: true, bankAccountId: "b1" }

describe("fee note actions", () => {
  it("only open notes take payments, only drafts cancel", () => {
    expect(canPay("DRAFT")).toBe(false); expect(canPay("PAID")).toBe(false); expect(canPay("PARTIAL")).toBe(true)
    expect(canCancel("DRAFT")).toBe(true); expect(canCancel("SENT")).toBe(false)
  })
  it("write-off needs an open note with a balance", () => {
    expect(canWriteOff("SENT", 10)).toBe(true); expect(canWriteOff("SENT", 0)).toBe(false); expect(canWriteOff("DRAFT", 10)).toBe(false)
  })
})

describe("paymentProblem", () => {
  it("accepts a good payment", () => expect(paymentProblem(base)).toBeNull())
  it("refuses overpayment", () => expect(paymentProblem({ ...base, amount: "100.50" })).toContain("still owed"))
  it("refuses a future date and a date before the invoice", () => {
    expect(paymentProblem({ ...base, date: "2026-12-09" })).toContain("future")
    expect(paymentProblem({ ...base, date: "2026-11-30" })).toContain("before")
  })
  it("needs a bank account when the ledger is on", () => {
    expect(paymentProblem({ ...base, bankAccountId: "" })).toContain("bank account")
    expect(paymentProblem({ ...base, bankAccountId: "", bankRequired: false })).toBeNull()
  })
})

describe("pickDefaultBank", () => {
  it("uses the last one if still available, a single one, or none", () => {
    expect(pickDefaultBank(["a", "b"], "b")).toBe("b")
    expect(pickDefaultBank(["a"], null)).toBe("a")
    expect(pickDefaultBank(["a", "b"], "zzz")).toBe("")
  })
})
