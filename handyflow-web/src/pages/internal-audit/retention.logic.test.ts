import { describe, it, expect } from "vitest"
import { activeHolds, pastRetention, reasonProblem, stateLabel, yearsProblem, type RetentionRegister } from "./retention.logic"

const reg: RetentionRegister = {
  years: 7, notice: "",
  holds: [
    { id: "h1", engagementId: null, engagementName: "All engagements", reason: "Litigation", placedAt: "", releasedAt: null, releaseReason: null },
    { id: "h2", engagementId: "e1", engagementName: "Payroll", reason: "Old", placedAt: "", releasedAt: "x", releaseReason: "done" },
  ],
  engagements: [
    { engagementId: "e1", name: "B", status: "CLOSED", endDate: null, issuedOn: null, retainUntil: "2024-05-01", state: "PAST_RETENTION", holdReason: null },
    { engagementId: "e2", name: "A", status: "CLOSED", endDate: null, issuedOn: null, retainUntil: "2023-01-01", state: "PAST_RETENTION", holdReason: null },
    { engagementId: "e3", name: "C", status: "CLOSED", endDate: null, issuedOn: null, retainUntil: "2030-01-01", state: "WITHIN_RETENTION", holdReason: null },
  ],
}

describe("retention logic", () => {
  it("labels states", () => { expect(stateLabel("HELD")).toBe("Legal hold"); expect(stateLabel("PAST_RETENTION")).toBe("Past retention"); expect(stateLabel("Z")).toBe("Z") })
  it("checks years", () => { expect(yearsProblem(0)).not.toBeNull(); expect(yearsProblem(7)).toBeNull(); expect(yearsProblem(31)).not.toBeNull(); expect(yearsProblem(2.5)).not.toBeNull() })
  it("checks reasons", () => { expect(reasonProblem("short")).not.toBeNull(); expect(reasonProblem("Litigation notice received")).toBeNull() })
  it("lists active holds only", () => { expect(activeHolds(reg).map(h => h.id)).toEqual(["h1"]) })
  it("lists past-retention engagements oldest first", () => { expect(pastRetention(reg).map(e => e.engagementId)).toEqual(["e2", "e1"]) })
})
