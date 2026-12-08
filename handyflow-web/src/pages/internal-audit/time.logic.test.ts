import { describe, expect, it } from "vitest"
import { entryProblem, isoDate, loadLabel, orderYear, planText, workedText, type EntryRow, type Worked } from "./time.logic"

const TODAY = "2026-12-08"
const row = (engagementName: string, load: string): EntryRow => ({ entryId: engagementName, area: "a", engagementId: engagementName, engagementName, plannedDays: 5, workedDays: 1, load, people: [] })

describe("time log", () => {
  it("accepts a sensible entry", () => {
    expect(entryProblem("7.5", TODAY, TODAY)).toBeNull()
    expect(entryProblem("0.25", "2026-09-09", TODAY)).toBeNull()
  })
  it("refuses bad hours", () => {
    for (const h of ["", "0", "-1", "abc", "1.3", "25"]) expect(entryProblem(h, TODAY, TODAY), h).not.toBeNull()
  })
  it("refuses future and old dates and a missing date", () => {
    expect(entryProblem("1", "2026-12-09", TODAY)).not.toBeNull()
    expect(entryProblem("1", "2026-09-08", TODAY)).not.toBeNull()
    expect(entryProblem("1", "", TODAY)).not.toBeNull()
  })
  it("formats a local date", () => { expect(isoDate(new Date(2026, 0, 5))).toBe("2026-01-05") })
  it("words totals and plan lines", () => {
    const w: Worked = { engagementId: "e", engagementName: "E", hours: 12, days: 1.5, entries: [{ id: "1", userId: "u", name: "A", workDate: TODAY, hours: 12, note: null }] }
    expect(workedText(w)).toBe("12 hours logged (1.5 days at 8 hours to a day).")
    expect(workedText({ ...w, entries: [] })).toBe("No time logged yet.")
    expect(planText({ plannedDays: 5, workedDays: 2.5 })).toBe("2.5 of 5 days")
    expect(loadLabel("OVER")).toBe("Over plan")
  })
  it("puts over-plan entries first", () => {
    expect(orderYear([row("c", "WITHIN"), row("b", "OVER"), row("a", "NOT_STARTED"), row("d", "OVER")]).map(r => r.engagementName)).toEqual(["b", "d", "a", "c"])
  })
})
