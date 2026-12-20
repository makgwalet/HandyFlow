import { describe, it, expect } from "vitest"
import { validSaId, monthsBetween, checkLease } from "./leaseRules"

const base = { startDate: "2027-01-01", endDate: "2027-12-31", monthlyRent: 8500, depositAmount: 8500, paymentDay: 1, escalationRate: 8, idNumber: "", email: "" }

describe("lease rules", () => {
  it("checks the SA ID digit and date", () => {
    expect(validSaId("8001015009087")).toBe(true)
    expect(validSaId("8001015009088")).toBe(false)
    expect(validSaId("8013015009087")).toBe(false)
    expect(validSaId("123")).toBe(false)
  })
  it("counts whole months", () => {
    expect(monthsBetween("2027-01-01", "2027-12-31")).toBe(11)
    expect(monthsBetween("2027-01-01", "2029-01-01")).toBe(24)
  })
  it("passes a normal lease with no problems", () => {
    expect(checkLease(base)).toEqual({ errors: [], warnings: [] })
  })
  it("stops an end before the start and a zero rent", () => {
    const r = checkLease({ ...base, endDate: "2026-12-31", monthlyRent: 0 })
    expect(r.errors.length).toBe(2)
  })
  it("warns on a long term, a big deposit and no end date", () => {
    expect(checkLease({ ...base, endDate: "2030-01-01" }).warnings.some(w => w.includes("24 months"))).toBe(true)
    expect(checkLease({ ...base, depositAmount: 40000 }).warnings.length).toBe(1)
    expect(checkLease({ ...base, endDate: "" }).warnings[0]).toContain("month to month")
  })
})
