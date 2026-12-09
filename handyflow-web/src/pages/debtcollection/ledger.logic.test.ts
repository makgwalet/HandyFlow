import { describe, it, expect } from "vitest"
import { paymentProblem, feeProblem, waiveProblem, reasonProblem, canReverse, signedAmount, outstandingDiffers } from "./ledger.logic"

describe("ledger.logic", () => {
  it("checks a payment", () => {
    const ok = { amount: "500", source: "EFT", reference: "", allocateToFees: "" }
    expect(paymentProblem(ok)).toBeNull()
    expect(paymentProblem({ ...ok, amount: "0" })).toMatch(/amount/)
    expect(paymentProblem({ ...ok, source: "" })).toMatch(/how/)
    expect(paymentProblem({ ...ok, allocateToFees: "600" })).toMatch(/more than the payment/)
    expect(paymentProblem({ ...ok, allocateToFees: "-1" })).toMatch(/negative/)
    expect(paymentProblem({ ...ok, allocateToFees: "0" })).toBeNull()
  })
  it("checks fee and waiver", () => {
    expect(feeProblem("")).not.toBeNull()
    expect(feeProblem("LETTER")).toBeNull()
    expect(waiveProblem("0", "x", 100)).toMatch(/amount/)
    expect(waiveProblem("150", "x", 100)).toMatch(/Only R 100.00/)
    expect(waiveProblem("50", " ", 100)).toMatch(/reason/)
    expect(waiveProblem("50", "Hardship", 100)).toBeNull()
    expect(reasonProblem("")).not.toBeNull()
  })
  it("reverses a payment once", () => {
    const all = [{ id: "a", entryType: "PAYMENT" }, { id: "b", entryType: "REVERSAL", reversalOfId: "a" }, { id: "c", entryType: "PAYMENT" }]
    expect(canReverse(all[0], all)).toBe(false)
    expect(canReverse(all[2], all)).toBe(true)
    expect(canReverse(all[1], all)).toBe(false)
  })
  it("signs amounts and spots differences", () => {
    expect(signedAmount({ entryType: "PAYMENT", amount: 100 })).toBe(100)
    expect(signedAmount({ entryType: "REVERSAL", amount: 100 })).toBe(-100)
    expect(signedAmount({ entryType: "FEE_WAIVER", amount: 20 })).toBe(-20)
    expect(outstandingDiffers(100, 100)).toBe(false)
    expect(outstandingDiffers(100, 90)).toBe(true)
    expect(outstandingDiffers(null, 90)).toBe(false)
  })
})
