import { describe, it, expect } from "vitest"
import { bodyProblem, canApprove, canEdit, statusText, worthShowing, type Minutes } from "./committeeMinutes.logic"

const m = (o: Partial<Minutes> = {}): Minutes => ({ meetingId: "m", meetingStatus: "HELD", exists: true, body: "text", status: "DRAFT", updatedBy: "Thandi Nkosi", updatedAt: "2027-02-10T09:00:00Z", approvedBy: null, approvedAt: null, ...o })

describe("committee minutes logic", () => {
  it("checks the length", () => {
    expect(bodyProblem("short")).not.toBeNull()
    expect(bodyProblem("The committee noted the report and asked for a follow-up.")).toBeNull()
    expect(bodyProblem("x".repeat(20001))).not.toBeNull()
  })
  it("says where the minutes stand", () => {
    expect(statusText(m({ meetingStatus: "PLANNED" }))).toBeNull()
    expect(statusText(m({ exists: false, status: null }))).toBe("No minutes have been written yet.")
    expect(statusText(m())).toBe("Draft, last saved by Thandi Nkosi on 2027-02-10. Not yet approved.")
    expect(statusText(m({ status: "APPROVED", approvedBy: "Sipho Dlamini", approvedAt: "2027-02-12T08:00:00Z" }))).toBe("Approved by Sipho Dlamini on 2027-02-12. Approved minutes cannot be changed.")
  })
  it("lets only the head edit and approve, and never after approval", () => {
    expect(canEdit(m(), true)).toBe(true)
    expect(canEdit(m(), false)).toBe(false)
    expect(canEdit(m({ status: "APPROVED" }), true)).toBe(false)
    expect(canEdit(m({ meetingStatus: "PLANNED" }), true)).toBe(false)
    expect(canApprove(m(), true)).toBe(true)
    expect(canApprove(m({ exists: false, status: null }), true)).toBe(false)
    expect(canApprove(m({ status: "APPROVED" }), true)).toBe(false)
    expect(canApprove(m(), false)).toBe(false)
  })
  it("shows the block only when there is something to read or write", () => {
    expect(worthShowing(m({ meetingStatus: "PLANNED" }), true)).toBe(false)
    expect(worthShowing(m({ exists: false, status: null }), false)).toBe(false)
    expect(worthShowing(m({ exists: false, status: null }), true)).toBe(true)
    expect(worthShowing(m(), false)).toBe(true)
  })
})
