import { describe, expect, it } from "vitest"
import { deadlineBody, deadlineProblem, emptyDeadline, overdueCount, visibleEntries, type CalendarEntry } from "./compliance.logic"

const e = (state: CalendarEntry["state"], dueDate: string, clientName = "A", clientId = "c1"): CalendarEntry => ({ itemId: dueDate + clientName, clientId, clientName, name: "Return", frequency: "MONTHLY", dueDate, state, doneAt: null })

describe("deadline form", () => {
  it("needs a client, a name and the right fields for its frequency", () => {
    expect(deadlineProblem(emptyDeadline())).not.toBeNull()
    expect(deadlineProblem({ ...emptyDeadline("c1"), name: "Return", dueDay: "25" })).toBeNull()
    expect(deadlineProblem({ ...emptyDeadline("c1"), name: "Return", dueDay: "32" })).not.toBeNull()
    expect(deadlineProblem({ ...emptyDeadline("c1"), name: "Return", frequency: "QUARTERLY", dueDay: "25" })).not.toBeNull()
    expect(deadlineProblem({ ...emptyDeadline("c1"), name: "Return", frequency: "QUARTERLY", dueDay: "25", anchorMonth: "2" })).toBeNull()
    expect(deadlineProblem({ ...emptyDeadline("c1"), name: "Renewal", frequency: "ONCE" })).not.toBeNull()
    expect(deadlineProblem({ ...emptyDeadline("c1"), name: "Renewal", frequency: "ONCE", dueDate: "2026-12-20" })).toBeNull()
  })
  it("sends only what its frequency uses", () => {
    expect(deadlineBody({ ...emptyDeadline("c1"), name: " Return ", dueDay: "25", anchorMonth: "3" })).toEqual({ name: "Return", frequency: "MONTHLY", dueDay: 25, anchorMonth: null, dueDate: null })
    expect(deadlineBody({ ...emptyDeadline("c1"), name: "Filing", frequency: "ANNUAL", dueDay: "30", anchorMonth: "6" })).toEqual({ name: "Filing", frequency: "ANNUAL", dueDay: 30, anchorMonth: 6, dueDate: null })
    expect(deadlineBody({ ...emptyDeadline("c1"), name: "Renewal", frequency: "ONCE", dueDate: "2026-12-20", dueDay: "5" })).toEqual({ name: "Renewal", frequency: "ONCE", dueDay: null, anchorMonth: null, dueDate: "2026-12-20" })
  })
})

describe("calendar list", () => {
  const rows = [e("UPCOMING", "2026-12-30"), e("DONE", "2026-11-25"), e("OVERDUE", "2026-12-01"), e("DUE_SOON", "2026-12-12", "B", "c2"), e("OVERDUE", "2026-11-20", "B", "c2")]
  it("orders overdue, due soon, upcoming and hides done by default", () => {
    expect(visibleEntries(rows, false).map(r => r.state)).toEqual(["OVERDUE", "OVERDUE", "DUE_SOON", "UPCOMING"])
    expect(visibleEntries(rows, false)[0].dueDate).toBe("2026-11-20")
    expect(visibleEntries(rows, true).at(-1)!.state).toBe("DONE")
  })
  it("can be limited to one client", () => { expect(visibleEntries(rows, true, "c2")).toHaveLength(2) })
  it("counts overdue", () => { expect(overdueCount(rows)).toBe(2) })
})
