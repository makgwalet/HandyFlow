import { describe, it, expect } from "vitest"
import { money, day, parseAmount } from "./format"

describe("property format", () => {
  it("money", () => {
    expect(money(12345.6)).toBe("R12,345.60")
    expect(money(-50)).toBe("-R50.00")
    expect(money(null)).toBe("—")
    expect(money("abc")).toBe("—")
  })
  it("day does not move with the time zone", () => {
    expect(day("2026-12-01")).toBe("1 Dec 2026")
    expect(day("2027-01-31T00:00:00")).toBe("31 Jan 2027")
    expect(day(null)).toBe("—")
  })
  it("parseAmount reads what people type", () => {
    expect(parseAmount("1234.5")).toBe(1234.5)
    expect(parseAmount("R1,234.50")).toBe(1234.5)
    expect(parseAmount("1 234,50")).toBe(1234.5)
    expect(parseAmount("0")).toBeNull()
    expect(parseAmount("12.345")).toBeNull()
    expect(parseAmount("abc")).toBeNull()
  })
})
