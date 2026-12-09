import { describe, it, expect } from "vitest"
import { extraText, overBy, priceText, usageText, type PlanLimit } from "./plan.logic"

const lim = (o: Partial<PlanLimit>): PlanLimit => ({ key: "k", label: "Client files", limit: 15, used: 10, status: "OK", enforced: false, extraUnitPrice: 25, extraCharge: 0, ...o })
const fmt = (n: number) => `R${n}`

describe("plan logic", () => {
  it("words usage with and without a limit", () => {
    expect(usageText(lim({}))).toBe("10 of 15")
    expect(usageText(lim({ limit: null, used: 40 }))).toBe("40 (no limit)")
  })
  it("works out how far over", () => {
    expect(overBy(lim({ used: 18 }))).toBe(3)
    expect(overBy(lim({ used: 15 }))).toBe(0)
    expect(overBy(lim({ limit: null, used: 99 }))).toBe(0)
  })
  it("shows a price only once approved", () => {
    expect(priceText({ monthlyExclVat: 449, approved: true }, fmt)).toMatch(/R449 a month excl. VAT/)
    expect(priceText({ monthlyExclVat: 449, approved: false }, fmt)).toBeNull()
    expect(priceText(null, fmt)).toBeNull()
  })
  it("says what extras cost", () => {
    expect(extraText(lim({ used: 18, extraCharge: 75 }), fmt)).toBe("3 over: R75 a month at R25 each")
    expect(extraText(lim({}), fmt)).toBe("Extra: R25 each a month")
    expect(extraText(lim({ extraUnitPrice: null }), fmt)).toBeNull()
  })
})
