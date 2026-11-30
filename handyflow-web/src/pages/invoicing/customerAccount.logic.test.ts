import { describe, it, expect } from "vitest"
import { ageing, bucketOf, cleanReceipts, daysOverdue, isAccount, netOwed } from "./customerAccount.logic"

describe("customer account", () => {
  it("counts days late from the due date", () => {
    expect(daysOverdue("2026-11-20", "2026-11-30")).toBe(10)
    expect(daysOverdue("2026-11-30", "2026-11-30")).toBe(0)
    expect(daysOverdue("2026-12-05", "2026-11-30")).toBe(-5)
    expect(daysOverdue(null, "2026-11-30")).toBe(0)
    expect(daysOverdue("junk", "2026-11-30")).toBe(0)
    expect(daysOverdue("2026-11-20T22:00:00Z", "2026-11-30")).toBe(10)
  })
  it("puts each age in its band", () => {
    expect([-3, 0, 1, 30, 31, 60, 61, 90, 91, 400].map(bucketOf)).toEqual(["current", "current", "d30", "d30", "d60", "d60", "d90", "d90", "d90p", "d90p"])
  })
  it("adds up what is owed in each band", () => {
    const out = ageing([
      { dueDate: "2026-12-10", balanceDue: 100 }, { dueDate: null, balanceDue: 50 }, { dueDate: "2026-11-20", balanceDue: 200.5 },
      { dueDate: "2026-10-15", balanceDue: 300 }, { dueDate: "2026-06-01", balanceDue: 400 }, { dueDate: "2026-11-25", balanceDue: 0.25 },
    ], "2026-11-30")
    expect(out).toEqual({ current: 150, d30: 200.75, d60: 300, d90: 0, d90p: 400 })
  })
  it("nets credit off what is owed, never below zero", () => {
    expect(netOwed({ owed: 1000, creditAvailable: 300 })).toBe(700)
    expect(netOwed({ owed: 100, creditAvailable: 300 })).toBe(0)
  })
  it("accepts only a usable reply", () => {
    expect(isAccount({ owed: 0, creditAvailable: 0, openInvoices: [] })).toBe(true)
    expect(isAccount({ owed: "0", creditAvailable: 0, openInvoices: [] })).toBe(false)
    expect(isAccount(null)).toBe(false)
    expect(cleanReceipts(undefined)).toEqual([])
    expect(cleanReceipts([null, { id: "r1" }, {}])).toHaveLength(1)
  })
})
