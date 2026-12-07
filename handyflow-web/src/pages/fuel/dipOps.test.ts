import { describe, expect, it } from "vitest"
import { dipBody, dipOutcome, toDipResult, validateDipLitres } from "./dipOps"

describe("blind dip (audit E3)", () => {
  it("needs a number the operator typed", () => {
    expect(validateDipLitres("")).toMatch(/enter/i)
    expect(validateDipLitres("   ")).toMatch(/enter/i)
    expect(validateDipLitres("abc")).toMatch(/number/i)
    expect(validateDipLitres("-5")).toMatch(/zero or more/i)
    expect(validateDipLitres("0")).toBeNull()
    expect(validateDipLitres("12450,5")).toBeNull()
  })

  it("refuses a reading above the tank's capacity", () => {
    expect(validateDipLitres("30001", 30000)).toMatch(/capacity/i)
    expect(validateDipLitres("30000", 30000)).toBeNull()
  })

  it("builds the request from what was typed", () => {
    expect(dipBody("12450,5", "2026-12-06T08:00:00Z", " Sipho ", "")).toEqual(
      { actualLitres: 12450.5, readAt: "2026-12-06T08:00:00Z", readBy: "Sipho", notes: null })
  })

  it("says short when fuel is missing (variance is actual minus book, so negative is a loss)", () => {
    const o = dipOutcome(toDipResult({ actualLitres: 11800, calculatedLitres: 12000, varianceLitres: -200, negativeVariance: true }))
    expect(o.tone).toBe("short")
    expect(o.difference).toMatch(/short by 200/i)
    expect(o.book).toMatch(/12.000 L/)
  })

  it("says over when there is more than the book", () => {
    const o = dipOutcome(toDipResult({ actualLitres: 12100, calculatedLitres: 12000, varianceLitres: 100, negativeVariance: false }))
    expect(o.tone).toBe("over")
    expect(o.difference).toMatch(/over by 100/i)
  })

  it("says it matches, and copes with no book level", () => {
    expect(dipOutcome(toDipResult({ actualLitres: 5, calculatedLitres: 5, varianceLitres: 0 })).tone).toBe("ok")
    const none = dipOutcome(toDipResult({ actualLitres: 5, calculatedLitres: null, varianceLitres: null }))
    expect(none.book).toBe("not available")
    expect(none.difference).toMatch(/no book level/i)
  })

  it("never shows NaN for a missing figure", () => {
    const d = toDipResult({ actualLitres: 10, calculatedLitres: "", varianceLitres: undefined })
    expect(d.calculatedLitres).toBeNull()
    expect(d.varianceLitres).toBeNull()
    expect(JSON.stringify(dipOutcome(d))).not.toMatch(/NaN/)
  })
})
