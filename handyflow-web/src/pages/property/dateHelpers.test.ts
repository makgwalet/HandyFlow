import { describe, it, expect } from "vitest"
import { todayLocal, nowLocalInput, ordinal } from "./dateHelpers"

describe("property date helpers", () => {
  it("uses the local calendar day, not the UTC day", () => {
    // 00:30 on 20 Dec local time; in UTC+2 that is still 19 Dec in UTC.
    const d = new Date(2026, 11, 20, 0, 30)
    expect(todayLocal(d)).toBe("2026-12-20")
    expect(nowLocalInput(d)).toBe("2026-12-20T00:30")
  })
  it("pads single digits", () => {
    expect(todayLocal(new Date(2026, 0, 5, 9, 7))).toBe("2026-01-05")
    expect(nowLocalInput(new Date(2026, 0, 5, 9, 7))).toBe("2026-01-05T09:07")
  })
  it("writes day ordinals correctly", () => {
    const want: Record<number, string> = { 1: "1st", 2: "2nd", 3: "3rd", 4: "4th", 11: "11th", 12: "12th", 13: "13th", 21: "21st", 22: "22nd", 23: "23rd", 24: "24th", 31: "31st" }
    for (const [n, w] of Object.entries(want)) expect(ordinal(Number(n))).toBe(w)
  })
})
