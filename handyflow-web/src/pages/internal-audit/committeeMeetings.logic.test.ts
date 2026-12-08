import { describe, it, expect } from "vitest"
import { canChangeMeeting, canDecide, decisionProblem, doneProblem, meetingProblem, meetingStatusLabel, openDecisionsText, orderMeetings, reportLabel, type MeetingRow } from "./committeeMeetings.logic"

const m = (o: Partial<MeetingRow>): MeetingRow => ({ id: "x", title: "t", meetingDate: "2027-01-01", status: "PLANNED", reports: 0, decisions: 0, openDecisions: 0, ...o })
describe("committee meetings logic", () => {
  it("labels and state", () => {
    expect(meetingStatusLabel("HELD")).toBe("Held"); expect(meetingStatusLabel("Z")).toBe("Z")
    expect(canChangeMeeting({ status: "PLANNED" })).toBe(true); expect(canChangeMeeting({ status: "HELD" })).toBe(false)
    expect(canDecide({ status: "HELD" })).toBe(true); expect(canDecide({ status: "PLANNED" })).toBe(false)
  })
  it("checks input", () => {
    expect(meetingProblem("", "2027-01-01")).not.toBeNull(); expect(meetingProblem("Q1", "")).not.toBeNull(); expect(meetingProblem("Q1", "2027-01-01")).toBeNull()
    expect(decisionProblem("short")).not.toBeNull(); expect(decisionProblem("Management to report back")).toBeNull()
    expect(doneProblem("ok")).not.toBeNull(); expect(doneProblem("Report tabled in June")).toBeNull()
  })
  it("orders upcoming first, then the past, newest first", () => {
    const rows = [m({ id: "past1", meetingDate: "2026-01-01", status: "HELD" }), m({ id: "later", meetingDate: "2027-06-01" }), m({ id: "soon", meetingDate: "2027-02-01" }), m({ id: "past2", meetingDate: "2026-09-01", status: "HELD" }), m({ id: "stale", meetingDate: "2026-03-01" })]
    expect(orderMeetings(rows, "2026-12-08").map(r => r.id)).toEqual(["soon", "later", "past2", "stale", "past1"])
  })
  it("words decisions and reports", () => {
    expect(openDecisionsText(m({}))).toBe(""); expect(openDecisionsText(m({ decisions: 2, openDecisions: 0 }))).toBe("all decisions done")
    expect(openDecisionsText(m({ decisions: 2, openDecisions: 1 }))).toBe("1 decision open"); expect(openDecisionsText(m({ decisions: 3, openDecisions: 2 }))).toBe("2 decisions open")
    expect(reportLabel({ title: "R", engagementName: "E", version: 2 })).toBe("R (E, version 2)")
  })
})
