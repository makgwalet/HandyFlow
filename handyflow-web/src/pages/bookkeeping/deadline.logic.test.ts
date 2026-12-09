import { describe, expect, it } from "vitest"
import { dueDayOf, monthName } from "./deadline.logic"

describe("deadlines", () => {
  it("names the month from an ISO date", () => { expect(monthName("2026-10-01")).toMatch(/2026/) })
  it("accepts a due day from 1 to 28 only", () => {
    expect(dueDayOf("10")).toBe(10)
    expect(dueDayOf(" 1 ")).toBe(1)
    expect(dueDayOf("28")).toBe(28)
    expect(dueDayOf("0")).toBeNull()
    expect(dueDayOf("29")).toBeNull()
    expect(dueDayOf("ten")).toBeNull()
    expect(dueDayOf("")).toBeNull()
  })
})
