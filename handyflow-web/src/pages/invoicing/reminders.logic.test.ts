import { describe, it, expect } from "vitest"
import { daysError, formatDays, parseDays, summary } from "./reminders.logic"

describe("reminder days", () => {
  it("reads and writes a list", () => {
    expect(parseDays(" 1, 3 ,7,")).toEqual([1, 3, 7])
    expect(formatDays([1, 3, 7])).toBe("1, 3, 7")
    expect(parseDays("")).toEqual([])
    expect(parseDays("2, x").some(Number.isNaN)).toBe(true)
    expect(parseDays("2.5").some(Number.isNaN)).toBe(true)
  })
  it("accepts a sensible ladder", () => {
    expect(daysError([1, 3, 7, 14, 30])).toBeNull()
    expect(daysError([5])).toBeNull()
    expect(daysError([1, 2, 3, 4, 5, 6])).toBeNull()
  })
  it("refuses the rest", () => {
    expect(daysError([])).toMatch(/at least one/)
    expect(daysError([1, 2, 3, 4, 5, 6, 7])).toMatch(/at most 6/)
    expect(daysError([0, 3])).toMatch(/between 1 and 365/)
    expect(daysError([1, 366])).toMatch(/between 1 and 365/)
    expect(daysError([NaN])).toMatch(/whole number/)
    expect(daysError([5, 3])).toMatch(/increasing/)
    expect(daysError([3, 3])).toMatch(/increasing/)
  })
  it("says what the settings do", () => {
    expect(summary({ enabled: true, ladder: [1, 3, 7], sendHour: 8, weekdaysOnly: true })).toBe("Customers are emailed 1, 3 and 7 days after an invoice is due, from 08:00 on weekdays.")
    expect(summary({ enabled: true, ladder: [1], sendHour: 9, weekdaysOnly: false })).toBe("Customers are emailed 1 day after an invoice is due, from 09:00.")
    expect(summary({ enabled: false, ladder: [1], sendHour: 8, weekdaysOnly: true })).toMatch(/are off/)
  })
})
