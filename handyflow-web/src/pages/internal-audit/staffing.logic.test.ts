import { describe, it, expect } from "vitest"
import { gapText, orderRows, summaryText, type StaffingRow, type StaffingView } from "./staffing.logic"

const row = (o: Partial<StaffingRow> = {}): StaffingRow => ({ entryId: "e", area: "Stores", engagementId: "g", engagementName: "Stores audit", engagementStatus: "FIELDWORK", plannedNotAssigned: [], assignedNotPlanned: [], matches: true, ...o })
const view = (o: Partial<StaffingView> = {}): StaffingView => ({ year: 2027, rows: [row()], differing: 0, entriesWithoutEngagement: 0, entriesWithoutAllocations: 0, ...o })

describe("staffing logic", () => {
  it("describes both kinds of gap", () => {
    expect(gapText(row())).toBeNull()
    expect(gapText(row({ matches: false, plannedNotAssigned: [{ userId: "1", name: "Thandi" }] }))).toBe("Allocated days but not assigned: Thandi.")
    expect(gapText(row({ matches: false, plannedNotAssigned: [{ userId: "1", name: "Thandi" }], assignedNotPlanned: [{ userId: "2", name: "Sipho" }, { userId: "3", name: "Anele" }] })))
      .toBe("Allocated days but not assigned: Thandi. Assigned but given no days in the plan: Sipho, Anele.")
  })
  it("summarises", () => {
    expect(summaryText(view({ rows: [] }))).toContain("No engagement")
    expect(summaryText(view())).toBe("All 1 engagement match the plan.")
    expect(summaryText(view({ rows: [row(), row()], differing: 1 }))).toBe("1 of 2 engagements differ from the plan.")
    expect(summaryText(view({ entriesWithoutEngagement: 2, entriesWithoutAllocations: 1 }))).toBe("All 1 engagement match the plan. 2 plan entries have no engagement yet; 1 engagement has no allocations to compare.")
  })
  it("puts differences first", () => {
    const r = orderRows([row({ area: "A" }), row({ area: "Z", matches: false }), row({ area: "B", matches: false })])
    expect(r.map(x => x.area)).toEqual(["B", "Z", "A"])
  })
})
