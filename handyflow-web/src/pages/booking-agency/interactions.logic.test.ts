import { describe, expect, it } from "vitest"
import { durationLabel, emptyInteractionForm, interactionFormError, interactionRequest, summaryLine, toLocalInput } from "./interactions.logic"

const NOW = new Date(2026, 11, 14, 10, 0)
const ok = { ...emptyInteractionForm(NOW), outcome: "BOOKED" as const, callerName: "Thandi", callerPhone: "082 555 1234", minutes: "4" }

describe("logging an interaction", () => {
  it("starts now, as an incoming call", () => {
    const f = emptyInteractionForm(NOW)
    expect(f.channel).toBe("CALL")
    expect(f.direction).toBe("IN")
    expect(f.startedLocal).toBe("2026-12-14T10:00")
    expect(toLocalInput(new Date(2026, 0, 5, 7, 3))).toBe("2026-01-05T07:03")
  })
  it("accepts a complete entry, and one with only an outcome", () => {
    expect(interactionFormError(ok, NOW)).toBeNull()
    expect(interactionFormError({ ...emptyInteractionForm(NOW), outcome: "SPAM" }, NOW)).toBeNull()
  })
  it("says what is wrong, in the server's words", () => {
    expect(interactionFormError({ ...ok, outcome: "" }, NOW)).toMatch(/what came of it/)
    expect(interactionFormError({ ...ok, startedLocal: "" }, NOW)).toMatch(/when it started/)
    expect(interactionFormError({ ...ok, startedLocal: "2026-12-14T10:30" }, NOW)).toMatch(/future/)
    expect(interactionFormError({ ...ok, startedLocal: "2026-12-14T10:04" }, NOW)).toBeNull()
    expect(interactionFormError({ ...ok, startedLocal: "2026-11-01T10:00" }, NOW)).toMatch(/31 days late/)
    expect(interactionFormError({ ...ok, callerPhone: "123" }, NOW)).toMatch(/too short/)
    expect(interactionFormError({ ...ok, minutes: "-1" }, NOW)).toMatch(/between 0 and 600/)
    expect(interactionFormError({ ...ok, minutes: "2.5" }, NOW)).toMatch(/whole number/)
    expect(interactionFormError({ ...ok, minutes: "601" }, NOW)).toMatch(/between 0 and 600/)
    expect(interactionFormError({ ...ok, notes: "x".repeat(2001) }, NOW)).toMatch(/too long/)
  })
  it("sends an exact start time and nulls for blanks", () => {
    const r = interactionRequest({ ...ok, callerName: " ", minutes: "", notes: "" })
    expect(r).toMatchObject({ channel: "CALL", direction: "IN", outcome: "BOOKED", callerName: null, callerPhone: "082 555 1234", durationMinutes: null, notes: null })
    expect(new Date(r.startedAt).getTime()).toBe(new Date(2026, 11, 14, 10, 0).getTime())
    expect(interactionRequest(ok).durationMinutes).toBe(4)
  })
})

describe("showing the log", () => {
  it("writes lengths in words", () => {
    expect(durationLabel(0)).toBe("-")
    expect(durationLabel(20)).toBe("under 1 min")
    expect(durationLabel(240)).toBe("4 min")
    expect(durationLabel(3900)).toBe("1 h 05 min")
  })
  it("sums a month in one sentence, most common outcome first", () => {
    expect(summaryLine({ month: "2026-12", total: 0, totalMinutes: 0, byOutcome: {}, byChannel: {} })).toBe("Nothing logged this month.")
    expect(summaryLine({ month: "2026-12", total: 5, totalMinutes: 18, byOutcome: { MESSAGE_TAKEN: 1, BOOKED: 3, SPAM: 1 }, byChannel: { CALL: 5 } }))
      .toBe("5 contacts handled, 18 minutes in all: 3 booked, 1 message taken, 1 spam.")
    expect(summaryLine({ month: "2026-12", total: 1, totalMinutes: 0, byOutcome: { INFO_GIVEN: 1 }, byChannel: { EMAIL: 1 } })).toBe("1 contact handled: 1 information given.")
  })
})
