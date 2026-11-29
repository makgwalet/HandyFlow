import { describe, expect, it } from "vitest"
import { compareAp, payablesBalance } from "./apReconciliation.logic"

describe("compareAp", () => {
  it("matches when the credit balance equals what the bills add up to", () => {
    const r = compareAp(-1500, 1500)
    expect(r.matches).toBe(true)
    expect(r.ledgerOwed).toBe(1500)
    expect(r.difference).toBe(0)
    expect(r.hints).toEqual([])
  })
  it("matches to the cent despite floating point", () => {
    expect(compareAp(-0.1 - 0.2, 0.3).matches).toBe(true)
  })
  it("a cent apart does not match", () => {
    expect(compareAp(-100.01, 100).matches).toBe(false)
  })
  it("the difference is ledger minus bills, with a hint for each direction", () => {
    const more = compareAp(-150, 100)
    expect(more.difference).toBe(50)
    expect(more.hints[0]).toContain("more is owed than the bills show")
    const less = compareAp(-100, 150)
    expect(less.difference).toBe(-50)
    expect(less.hints[0]).toContain("less is owed than the bills show")
  })
  it("an empty ledger and no bills match", () => {
    expect(compareAp(null, 0).matches).toBe(true)
    expect(compareAp(0, undefined).ledgerOwed).toBe(0)
  })
  it("a debit balance on payables is shown as owed negatively", () => {
    expect(compareAp(40, 0).ledgerOwed).toBe(-40)
  })
})

describe("payablesBalance", () => {
  it("finds account 2010", () => {
    expect(payablesBalance([{ accountCode: "1100", balance: 5 }, { accountCode: "2010", balance: -9 }])).toBe(-9)
  })
  it("is null when there is no 2010", () => {
    expect(payablesBalance([{ accountCode: "1100", balance: 5 }])).toBeNull()
    expect(payablesBalance(undefined)).toBeNull()
  })
})
