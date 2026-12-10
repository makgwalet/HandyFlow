import { describe, it, expect } from "vitest"
import { ratioText, statementRatios } from "./auditPractice.logic"

const p = (c: number | null, r: number | null) => ({ current: c, prior: r })
const row = (rows: ReturnType<typeof statementRatios>, k: string) => rows.find(r => r.key === k)!

describe("statementRatios", () => {
  const t = { assets: p(1500, 200), liabilities: p(300, 50), equity: p(700, 100), result: p(500, 50), income: p(2000, 400), expenses: p(1500, 350) }
  it("works out the margins, returns and shares", () => {
    const r = statementRatios(t)
    expect(row(r, "margin").current).toBeCloseTo(0.25)
    expect(row(r, "margin").prior).toBeCloseTo(0.125)
    expect(row(r, "expenses").current).toBeCloseTo(0.75)
    expect(row(r, "roa").current).toBeCloseTo(500 / 1500)
    expect(row(r, "equityRatio").current).toBeCloseTo(1200 / 1500)
    expect(row(r, "gearing").current).toBeCloseTo(300 / 1200)
  })
  it("works out the change on the prior year, using the size of a negative prior result", () => {
    const r = statementRatios(t)
    expect(row(r, "incomeChange").current).toBeCloseTo(4)
    expect(row(r, "expenseChange").current).toBeCloseTo((1500 - 350) / 350)
    const loss = statementRatios({ ...t, result: p(100, -200) })
    expect(row(loss, "resultChange").current).toBeCloseTo(1.5)
  })
  it("leaves a ratio empty rather than dividing by zero or by a missing figure", () => {
    const r = statementRatios({ ...t, income: p(0, null), assets: p(0, null), result: p(500, null) })
    expect(row(r, "margin").current).toBeNull()
    expect(row(r, "roa").current).toBeNull()
    expect(row(r, "margin").prior).toBeNull()
    expect(row(r, "incomeChange").current).toBeNull()
    expect(row(statementRatios({ ...t, equity: p(-500, 100) }), "gearing").current).toBeNull() // equity plus result is zero
  })
  it("words the values", () => {
    expect(ratioText(0.25, "percent")).toBe("25.0%")
    expect(ratioText(0.25, "times")).toBe("0.25 times")
    expect(ratioText(null, "percent")).toBe("–")
    expect(ratioText(Infinity, "times")).toBe("–")
  })
})
