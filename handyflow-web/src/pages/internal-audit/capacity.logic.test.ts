import { describe, it, expect } from "vitest"
import { addableUsers, auditorLoadLabel, daysInputProblem, entryLoadLabel, fmtDays, needsAttention, totalsText, warnings, type CapacityView } from "./capacity.logic"

const t = { available: 400, budgeted: 380, allocated: 300, overAllocated: 0, unstaffed: 0, withoutBudget: 0 }
describe("capacity logic", () => {
  it("labels loads", () => { expect(auditorLoadLabel("FULL")).toBe("Nearly full"); expect(entryLoadLabel("UNSTAFFED")).toBe("Nobody allocated"); expect(entryLoadLabel("X")).toBe("X") })
  it("flags what needs attention", () => { expect(needsAttention("OVER")).toBe(true); expect(needsAttention("OK")).toBe(false); expect(needsAttention("MATCHED")).toBe(false) })
  it("formats days", () => { expect(fmtDays(12)).toBe("12"); expect(fmtDays(12.5)).toBe("12.5"); expect(fmtDays(null)).toBe("-") })
  it("checks day input", () => {
    expect(daysInputProblem("12.5", 366)).toBeNull()
    expect(daysInputProblem("", 366)).not.toBeNull()
    expect(daysInputProblem("", 366, true)).toBeNull()
    expect(daysInputProblem("abc", 366)).not.toBeNull()
    expect(daysInputProblem("-1", 366)).not.toBeNull()
    expect(daysInputProblem("367", 366)).not.toBeNull()
    expect(daysInputProblem("1.3", 366)).toBe("Use whole or half days.")
  })
  it("words totals and warnings", () => {
    expect(totalsText(t)).toBe("400 days available, 380 budgeted, 300 allocated")
    expect(warnings(t)).toEqual([])
    expect(warnings({ ...t, overAllocated: 2, unstaffed: 1, withoutBudget: 3, budgeted: 450 })).toEqual([
      "2 auditors are allocated more days than they have.", "1 plan entry has a budget but nobody allocated.", "3 plan entries have no budget.", "The plan budgets 50 more days than the team has."])
    expect(warnings({ ...t, available: 0, budgeted: 50 })).toEqual([])
  })
  it("offers only users not yet listed", () => {
    const v = { year: 2027, planExists: true, totals: t, entries: [], auditors: [{ userId: "a", name: "A", availableDays: 1, note: null, allocatedDays: 0, remainingDays: 1, load: "OK" }] } as CapacityView
    expect(addableUsers([{ id: "a" }, { id: "b" }], v)).toEqual([{ id: "b" }])
  })
})
