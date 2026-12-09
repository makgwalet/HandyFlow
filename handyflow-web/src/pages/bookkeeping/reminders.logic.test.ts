import { describe, expect, it } from "vitest"
import { reminderDaysOf, remindersSummary } from "./reminders.logic"

describe("client reminder days", () => {
  it("accepts whole numbers from 2 to 60", () => {
    expect(reminderDaysOf("7")).toBe(7)
    expect(reminderDaysOf(" 2 ")).toBe(2)
    expect(reminderDaysOf("60")).toBe(60)
  })
  it("refuses everything else", () => {
    for (const t of ["", "1", "61", "7.5", "-3", "abc", "100"]) expect(reminderDaysOf(t)).toBeNull()
  })
  it("says what on and off mean", () => {
    expect(remindersSummary(true, 7)).toMatch(/7 days.*up to 3 reminders/)
    expect(remindersSummary(false, 7)).toMatch(/not emailed/)
  })
})
