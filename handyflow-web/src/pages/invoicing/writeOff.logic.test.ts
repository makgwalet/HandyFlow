import { describe, it, expect } from "vitest"
import { canDecide, cannotWriteOff, recoveryError, requestError, totalRecovered, totalWrittenOff, vatText } from "./writeOff.logic"

describe("write-off rules on screen", () => {
  it("only an open invoice with a balance and nothing waiting can be written off", () => {
    expect(cannotWriteOff("OVERDUE", 100, false)).toBeNull()
    expect(cannotWriteOff("PAID", 100, false)).toMatch(/open invoice/)
    expect(cannotWriteOff("ISSUED", 0, false)).toMatch(/Nothing is owing/)
    expect(cannotWriteOff("ISSUED", 100, true)).toMatch(/already waiting/)
  })
  it("checks amount and reason", () => {
    expect(requestError("", 100, "gone")).toMatch(/amount/)
    expect(requestError("0", 100, "gone")).toMatch(/amount/)
    expect(requestError("100.01", 100, "gone")).toMatch(/more than/)
    expect(requestError("100", 100, "  ")).toMatch(/why/)
    expect(requestError("100", 100, "Customer untraceable")).toBeNull()
    expect(requestError("40", 100, "Customer untraceable")).toBeNull()
  })
  it("a recovery needs a bank account and cannot exceed what is unrecovered", () => {
    expect(recoveryError("10", "", 100, 0)).toMatch(/bank account/)
    expect(recoveryError("60", "b1", 100, 50)).toMatch(/Only/)
    expect(recoveryError("50", "b1", 100, 50)).toBeNull()
  })
  it("totals count only approved write-offs", () => {
    const rows = [{ status: "APPROVED", amount: 100, recovered: 20 }, { status: "REVERSED", amount: 50, recovered: 0 }, { status: "REQUESTED", amount: 30, recovered: 0 }] as never[]
    expect(totalWrittenOff(rows)).toBe(100)
    expect(totalRecovered(rows)).toBe(20)
  })
  it("the person who asked cannot decide their own request", () => {
    expect(canDecide({ status: "REQUESTED", requestedBy: "u1" }, "u1")).toBe(false)
    expect(canDecide({ status: "REQUESTED", requestedBy: "u1" }, "u2")).toBe(true)
    expect(canDecide({ status: "APPROVED", requestedBy: "u1" }, "u2")).toBe(false)
  })
  it("says what happens to the VAT", () => {
    expect(vatText({ status: "REQUESTED", reliefClaimed: false, vatAmount: 0, reliefNote: null })).toMatch(/approved/)
    expect(vatText({ status: "APPROVED", reliefClaimed: true, vatAmount: 15, reliefNote: null })).toMatch(/15/)
    expect(vatText({ status: "APPROVED", reliefClaimed: false, vatAmount: 0, reliefNote: "cash-basis company" })).toMatch(/cash-basis/)
  })
})
