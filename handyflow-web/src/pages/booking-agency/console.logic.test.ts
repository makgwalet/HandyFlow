import { describe, expect, it } from "vitest"
import { bookedLogDraft, canSearch, filterFaqs, telHref, workspaceLink } from "./console.logic"

describe("agent console logic", () => {
  it("starts searching at two characters", () => {
    expect(canSearch("g")).toBe(false)
    expect(canSearch(" g ")).toBe(false)
    expect(canSearch("gl")).toBe(true)
  })
  it("makes phone links from messy numbers", () => {
    expect(telHref("082 555 1234")).toBe("tel:0825551234")
    expect(telHref("+27 (82) 555-1234")).toBe("tel:+27825551234")
    expect(telHref("12")).toBeNull()
    expect(telHref(null)).toBeNull()
  })
  it("links to the client's own screen", () => {
    expect(workspaceLink("c1")).toBe("/booking-agency?client=c1&tab=diary")
    expect(workspaceLink("c 1", "bookings")).toBe("/booking-agency?client=c%201&tab=bookings")
  })
  it("filters questions by question or answer", () => {
    const f = [{ question: "Walk-ins?", answer: "Yes if there is space" }, { question: "Hours?", answer: "9 to 5, closed Sunday" }]
    expect(filterFaqs(f, "")).toHaveLength(2)
    expect(filterFaqs(f, "walk")).toEqual([f[0]])
    expect(filterFaqs(f, "SUNDAY")).toEqual([f[1]])
    expect(filterFaqs(f, "zzz")).toEqual([])
  })
})

describe("log draft after a booking", () => {
  const b = { bookingNumber: "BK00042", customerName: "Thandi Mokoena", customerPhone: "082 555 1234", offeringName: "Haircut", resourceName: "Nomsa", startDatetime: "2026-12-15T10:30:00" }
  it("fills in the outcome, the caller and one line of facts", () => {
    expect(bookedLogDraft(b)).toEqual({ outcome: "BOOKED", callerName: "Thandi Mokoena", callerPhone: "082 555 1234", notes: "Booked BK00042: Haircut, 2026-12-15 10:30 with Nomsa" })
  })
  it("copes with no phone and no person", () => {
    const d = bookedLogDraft({ ...b, customerPhone: null, resourceName: "" })
    expect(d.callerPhone).toBe("")
    expect(d.notes).toBe("Booked BK00042: Haircut, 2026-12-15 10:30")
  })
  it("never goes over the log's notes limit", () => {
    expect((bookedLogDraft({ ...b, offeringName: "x".repeat(5000) }).notes ?? "").length).toBe(2000)
  })
})
