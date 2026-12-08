import { describe, expect, it } from "vitest"
import { isoDate, plusDaysIso } from "./localDate"

describe("local dates", () => {
  it("uses the local calendar day, not UTC", () => {
    // 00:30 local on 8 Dec is still 8 Dec, whatever UTC says
    expect(isoDate(new Date(2026, 11, 8, 0, 30))).toBe("2026-12-08")
    expect(isoDate(new Date(2026, 11, 8, 23, 59))).toBe("2026-12-08")
  })
  it("pads month and day", () => { expect(isoDate(new Date(2027, 0, 5))).toBe("2027-01-05") })
  it("adds days across a month end", () => { expect(plusDaysIso(30, new Date(2026, 11, 8))).toBe("2027-01-07") })
})
