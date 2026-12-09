import { describe, it, expect } from "vitest"
import { completeProblem, snoozeProblem, dueLabel, isOverdue, needsNotes } from "./mywork.logic"

const today = new Date(2026, 11, 9) // 9 Dec 2026

describe("mywork.logic", () => {
  it("requires an outcome, and notes for the vague ones", () => {
    expect(completeProblem("", "")).toMatch(/outcome/)
    expect(completeProblem("OTHER", " ")).toMatch(/note/)
    expect(completeProblem("NO_ACTION_REQUIRED", "")).toMatch(/note/)
    expect(completeProblem("CONTACT_MADE", "")).toBeNull()
    expect(needsNotes("PTP_CAPTURED")).toBe(false)
  })
  it("snooze needs a future date and a reason", () => {
    expect(snoozeProblem("", "x", today)).toMatch(/date/)
    expect(snoozeProblem("2026-12-09", "x", today)).toMatch(/future/)
    expect(snoozeProblem("2026-12-10", " ", today)).toMatch(/reason/)
    expect(snoozeProblem("2026-12-10", "Debtor away", today)).toBeNull()
  })
  it("labels due dates", () => {
    expect(dueLabel("2026-12-09", today)).toBe("due today")
    expect(dueLabel("2026-12-06", today)).toBe("3 days overdue")
    expect(dueLabel("2026-12-08", today)).toBe("1 day overdue")
    expect(dueLabel("2026-12-11", today)).toBe("due in 2 days")
    expect(dueLabel(null, today)).toBe("")
    expect(isOverdue("2026-12-01", today)).toBe(true)
    expect(isOverdue("2026-12-20", today)).toBe(false)
  })
})
