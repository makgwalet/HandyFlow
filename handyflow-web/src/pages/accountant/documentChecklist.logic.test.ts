import { describe, expect, it } from "vitest"
import { checklistSummary, CHECKLIST_STATUS_LABEL, dueDateProblem } from "./documentChecklist.logic"

describe("documentChecklist.logic", () => {
  it("summarises", () => {
    expect(checklistSummary({ received: 0, requested: 0, missing: 0, items: [] })).toMatch(/No checklist/)
    expect(checklistSummary({ received: 7, requested: 0, missing: 0, items: new Array(7) })).toBe("All 7 usual documents received.")
    expect(checklistSummary({ received: 3, requested: 1, missing: 3, items: new Array(7) })).toBe("3 of 7 received, 1 asked for, 3 still missing.")
  })
  it("refuses a past due date and allows none or today", () => {
    expect(dueDateProblem("2026-12-01", "2026-12-03")).not.toBeNull()
    expect(dueDateProblem("2026-12-03", "2026-12-03")).toBeNull()
    expect(dueDateProblem("", "2026-12-03")).toBeNull()
  })
  it("labels every status", () => {
    for (const s of ["RECEIVED", "REQUESTED", "MISSING"]) expect(CHECKLIST_STATUS_LABEL[s]).toBeTruthy()
  })
})
