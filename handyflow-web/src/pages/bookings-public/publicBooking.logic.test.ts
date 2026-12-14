import { describe, expect, it } from "vitest"
import {
  detailsError, durationText, failureText, hm, localIso, longDate, showPrice, staffFor, statusText, upcomingDays, type PublicService,
} from "./publicBooking.logic"

const staff = [{ id: "a", name: "Nomsa" }, { id: "b", name: "Sipho" }]
const svc = (staffIds: string[]): PublicService => ({ id: "s", name: "Cut", durationMinutes: 30, staffIds })

describe("days", () => {
  it("writes a local day with no UTC shift", () => {
    expect(localIso(new Date(2026, 11, 5, 23, 59))).toBe("2026-12-05")
    expect(localIso(new Date(2026, 0, 1, 0, 1))).toBe("2026-01-01")
  })
  it("lists consecutive days from today and crosses the year end", () => {
    const d = upcomingDays(new Date(2026, 11, 30, 22, 0), 4)
    expect(d.map(x => x.iso)).toEqual(["2026-12-30", "2026-12-31", "2027-01-01", "2027-01-02"])
    expect(d[0].weekday).toBe("Today")
    expect(d[1].weekday).toBe("Thu")
    expect(d[2].label).toBe("1 Jan")
  })
  it("writes a long date", () => {
    expect(longDate("2026-12-15")).toBe("Tuesday 15 December 2026")
  })
  it("trims seconds", () => {
    expect(hm("09:00:00")).toBe("09:00")
    expect(hm("09:00")).toBe("09:00")
  })
})

describe("staff", () => {
  it("shows only the people who do the service", () => {
    expect(staffFor(svc(["b"]), staff).map(s => s.name)).toEqual(["Sipho"])
  })
  it("falls back to everyone when none are listed", () => {
    expect(staffFor(svc([]), staff)).toHaveLength(2)
    expect(staffFor(undefined, staff)).toEqual([])
  })
})

describe("details", () => {
  const ok = { name: "Thandi", email: "t@x.co.za", phone: "082 555 0101", consent: true }
  it("accepts good details", () => { expect(detailsError(ok)).toBeNull() })
  it("says what to fix", () => {
    expect(detailsError({ ...ok, name: " " })).toContain("name")
    expect(detailsError({ ...ok, email: "nope" })).toContain("email")
    expect(detailsError({ ...ok, phone: "abc" })).toContain("phone")
    expect(detailsError({ ...ok, consent: false })).toContain("tick")
  })
  it("lets the phone be empty", () => { expect(detailsError({ ...ok, phone: "" })).toBeNull() })
})

describe("wording", () => {
  it("shows a price only when there is one", () => {
    expect(showPrice(350)).toBe(true)
    expect(showPrice(0)).toBe(false)
    expect(showPrice(null)).toBe(false)
  })
  it("writes durations", () => {
    expect(durationText(45)).toBe("45 min")
    expect(durationText(60)).toBe("1 h")
    expect(durationText(90)).toBe("1 h 30 min")
  })
  it("names statuses plainly", () => {
    expect(statusText("PENDING")).toBe("Waiting for confirmation")
    expect(statusText("CANCELLED")).toBe("Cancelled")
  })
  it("uses the server's message, or a rate-limit line", () => {
    expect(failureText({ response: { status: 409, data: { message: "This time was just taken." } } }, "x")).toBe("This time was just taken.")
    expect(failureText({ response: { status: 429 } }, "x")).toContain("Too many")
    expect(failureText(new Error("net"), "Could not book.")).toBe("Could not book.")
  })
})
