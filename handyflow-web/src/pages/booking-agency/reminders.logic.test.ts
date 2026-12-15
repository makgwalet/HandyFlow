import { describe, expect, it } from "vitest"
import { counts, headline, kindLabel, ofKind, problems, stateLabel, stateTone } from "./reminders.logic"
import type { ReminderSent, ReminderUpcoming } from "../../types/bookingAgency.types"

const up = (state: ReminderUpcoming["state"], over: Partial<ReminderUpcoming> = {}): ReminderUpcoming => ({
  clientId: "c1", clientName: "Glow", bookingNumber: "B1", customerName: "Thandi", customerEmail: "t@x.co", offering: "Haircut",
  start: "2026-12-20T10:00:00", state, reason: "r", goesOutFrom: null, willSend: state === "WAITING" || state === "DUE_NOW", ...over,
})

describe("reminder log", () => {
  it("counts each kind of outcome", () => {
    const c = counts([up("SENT"), up("WAITING"), up("DUE_NOW"), up("NO_EMAIL"), up("OFF"), up("OFF"), up("TOO_CLOSE")])
    expect(c).toEqual({ sent: 1, willSend: 2, noEmail: 1, off: 2, tooClose: 1 })
  })
  it("lists only what staff can act on", () => {
    expect(problems([up("SENT"), up("WAITING"), up("NO_EMAIL"), up("OFF")]).map(r => r.state)).toEqual(["NO_EMAIL", "OFF"])
  })
  it("says everything is fine when it is", () => {
    expect(headline([up("SENT"), up("WAITING")])).toBe("All 2 bookings in the next two days have a reminder sent or on the way.")
    expect(headline([up("WAITING")])).toBe("All 1 booking in the next two days has a reminder sent or on the way.")
  })
  it("says what is missing first", () => {
    expect(headline([up("NO_EMAIL"), up("NO_EMAIL"), up("OFF"), up("WAITING")]))
      .toBe("3 bookings in the next two days will not get a reminder: 2 with no customer email, 1 for clients with reminders switched off.")
  })
  it("handles an empty two days", () => { expect(headline([])).toBe("No confirmed bookings in the next two days.") })
  it("labels states and kinds", () => {
    expect(stateLabel("DUE_NOW")).toBe("Going out soon")
    expect(stateTone("NO_EMAIL")).toBe("warning")
    expect(stateTone("SENT")).toBe("success")
    expect(kindLabel("INVOICE")).toBe("Payment reminder")
  })
  it("filters sent entries by kind", () => {
    const rows = [{ kind: "BOOKING" }, { kind: "INVOICE" }, { kind: "BOOKING" }] as ReminderSent[]
    expect(ofKind(rows, "BOOKING")).toHaveLength(2)
    expect(ofKind(rows, "ALL")).toHaveLength(3)
  })
})
