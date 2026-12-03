import { describe, expect, it } from "vitest"
import { sparkPoints, TREND_LABEL } from "./practice.logic"

describe("sparkPoints", () => {
  it("needs two points", () => {
    expect(sparkPoints([], 100, 20)).toBeNull()
    expect(sparkPoints([3], 100, 20)).toBeNull()
  })
  it("puts the lowest value at the bottom and the highest at the top, first to last across the width", () => {
    const pts = sparkPoints([0, 10], 100, 20, 2)!.split(" ")
    expect(pts).toEqual(["2.0,18.0", "98.0,2.0"])
  })
  it("draws a flat line in the middle of the range without dividing by zero", () => {
    const pts = sparkPoints([5, 5, 5], 100, 20, 2)!.split(" ")
    expect(pts).toHaveLength(3)
    expect(new Set(pts.map(p => p.split(",")[1])).size).toBe(1)
  })
  it("accepts numbers sent as strings", () => {
    expect(sparkPoints(["1.50", "3.00"], 50, 10)).not.toBeNull()
  })
})

describe("TREND_LABEL", () => {
  it("has plain wording for every direction", () => {
    for (const k of ["BETTER", "WORSE", "SAME", "UNKNOWN"]) expect(TREND_LABEL[k]).toBeTruthy()
  })
})
