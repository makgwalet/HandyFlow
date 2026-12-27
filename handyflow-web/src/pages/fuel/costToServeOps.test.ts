import { describe, it, expect } from "vitest"
import { rowCaveats, losesMoneyToServe } from "./costToServeOps"

describe("costToServeOps", () => {
  it("caveats say which part of a customer's figure is estimated", () => {
    expect(rowCaveats({ deliveries: 4, deliveriesWithoutDistance: 0, deliveriesWithEstimatedHours: 0 })).toEqual([])
    const c = rowCaveats({ deliveries: 4, deliveriesWithoutDistance: 2, deliveriesWithEstimatedHours: 1 })
    expect(c[0]).toMatch(/2 of 4.*no site distance/); expect(c[1]).toMatch(/1 of 4.*estimated driver hours/)
  })
  it("flags a customer that is profitable on margin but loses money once service is counted", () => {
    expect(losesMoneyToServe({ margin: 500, netMargin: -100 })).toBe(true)
    expect(losesMoneyToServe({ margin: 500, netMargin: 100 })).toBe(false)
    expect(losesMoneyToServe({ margin: -50, netMargin: -100 })).toBe(false)
  })
})
