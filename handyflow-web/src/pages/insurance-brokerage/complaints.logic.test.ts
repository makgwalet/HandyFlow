import { describe, expect, it } from "vitest"
import { complaintProblem, complaintRequest, daysOpenText, nextMove, noteProblem, registerLine, statusLabel } from "./complaints.logic"

const today = "2026-12-19"
const ok = { clientId: "c1", receivedOn: "2026-12-10", subject: "Slow claim handling", details: "" }

describe("checking a complaint", () => {
  it("accepts a good one", () => {
    expect(complaintProblem(ok, today, true)).toBeNull()
    expect(complaintProblem({ ...ok, receivedOn: today, details: "More detail" }, today, true)).toBeNull()
  })
  it("needs a client only when adding", () => {
    expect(complaintProblem({ ...ok, clientId: "" }, today, true)).toBe("Choose the client")
    expect(complaintProblem({ ...ok, clientId: "" }, today, false)).toBeNull()
  })
  it("needs a date that is not in the future", () => {
    expect(complaintProblem({ ...ok, receivedOn: "" }, today, true)).toBe("Enter the date the complaint was received")
    expect(complaintProblem({ ...ok, receivedOn: "2026-12-20" }, today, true)).toBe("The date received cannot be in the future")
  })
  it("needs a subject of sensible length", () => {
    expect(complaintProblem({ ...ok, subject: "ab" }, today, true)).toBe("Say what the complaint is about in a few words")
    expect(complaintProblem({ ...ok, subject: "s".repeat(201) }, today, true)).toBe("The subject is too long")
    expect(complaintProblem({ ...ok, subject: "s".repeat(200) }, today, true)).toBeNull()
  })
  it("limits the details and refuses identity numbers", () => {
    expect(complaintProblem({ ...ok, details: "d".repeat(1001) }, today, true)).toBe("The details are too long")
    expect(complaintProblem({ ...ok, details: "d".repeat(1000) }, today, true)).toBeNull()
    expect(complaintProblem({ ...ok, subject: "id 8001015009087" }, today, true)).toBe("Do not put identity numbers in a complaint")
    expect(complaintProblem({ ...ok, details: "800101 5009 087" }, today, true)).toBe("Do not put identity numbers in a complaint")
    expect(complaintProblem({ ...ok, details: "ref 123456789012" }, today, true)).toBeNull()
  })
  it("sends trimmed text and null for no details", () => {
    expect(complaintRequest({ ...ok, subject: " Slow ", details: "  " })).toEqual({ clientId: "c1", receivedOn: "2026-12-10", subject: "Slow", details: null })
    expect(complaintRequest({ ...ok, details: " more " }).details).toBe("more")
  })
})

describe("next move", () => {
  it("goes one step at a time", () => {
    expect(nextMove("RECEIVED")).toEqual({ to: "INVESTIGATING", label: "Start investigating", needsNote: false })
    expect(nextMove("INVESTIGATING")).toEqual({ to: "RESOLVED", label: "Resolve", needsNote: true })
    expect(nextMove("RESOLVED")).toEqual({ to: "CLOSED", label: "Close", needsNote: false })
  })
  it("offers nothing once closed", () => expect(nextMove("CLOSED")).toBeNull())
})

describe("outcome note", () => {
  it("needs a few words, not too long, no identity number", () => {
    expect(noteProblem("no")).toBe("Say how it was resolved in a few words")
    expect(noteProblem("x".repeat(501))).toBe("The note is too long")
    expect(noteProblem("x".repeat(500))).toBeNull()
    expect(noteProblem("id 8001015009087")).toBe("Do not put identity numbers in a note")
    expect(noteProblem("Apologised and paid the excess")).toBeNull()
  })
})

describe("wording", () => {
  it("says how long a complaint has been open or took", () => {
    expect(daysOpenText(1, "RECEIVED")).toBe("Open for 1 day")
    expect(daysOpenText(5, "INVESTIGATING")).toBe("Open for 5 days")
    expect(daysOpenText(7, "CLOSED")).toBe("Took 7 days")
    expect(daysOpenText(1, "CLOSED")).toBe("Took 1 day")
  })
  it("counts open complaints", () => {
    expect(registerLine([])).toBe("No complaints to show.")
    expect(registerLine([{ status: "CLOSED" }])).toBe("Every complaint here is closed.")
    expect(registerLine([{ status: "RECEIVED" }, { status: "CLOSED" }])).toBe("1 complaint is still open.")
    expect(registerLine([{ status: "RECEIVED" }, { status: "RESOLVED" }])).toBe("2 complaints are still open.")
  })
  it("labels statuses", () => expect(statusLabel("INVESTIGATING")).toBe("Investigating"))
})
