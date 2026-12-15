import { describe, it, expect } from "vitest"
import { box, columns, columnOf, lanes, live, newBookingLink, range, readNewBooking, canDrag, dropStart, moveQuestion, sheetFileName, sheetUrl, timeAtY, NO_PERSON, type DayBooking } from "./dayview.logic"

const b = (id: string, staffId: string | null, s: string, e: string, status = "CONFIRMED", dur = 30): DayBooking => ({ id, staffId, startTime: s, endTime: e, durationMinutes: dur, status })
const people = [{ id: "a", name: "Nomsa" }, { id: "b", name: "Sipho" }]

describe("day view columns", () => {
  it("has one column per person and a spare one only when something is unassigned", () => {
    expect(columns(people, [b("1", "a", "09:00", "10:00")]).map(c => c.title)).toEqual(["Nomsa", "Sipho"])
    expect(columns(people, [b("1", null, "09:00", "10:00")]).map(c => c.title)).toEqual(["Nomsa", "Sipho", "Not assigned"])
    expect(columns(people, [b("1", "gone", "09:00", "10:00")]).map(c => c.key)).toEqual(["a", "b", NO_PERSON])
  })
  it("with no staff at all there is one column for the business", () => {
    expect(columns([], []).map(c => c.title)).toEqual(["Bookings"])
  })
  it("puts a booking in its person's column, or the spare one", () => {
    const cols = columns(people, [b("1", null, "09:00", "10:00")])
    expect(columnOf(b("1", "b", "09:00", "10:00"), cols)).toBe("b")
    expect(columnOf(b("2", null, "09:00", "10:00"), cols)).toBe(NO_PERSON)
  })
  it("leaves cancelled and no-show bookings out of the grid", () => {
    expect(live([b("1", "a", "09:00", "10:00", "CANCELLED"), b("2", "a", "10:00", "11:00", "NO_SHOW"), b("3", "a", "11:00", "12:00")]).map(x => x.id)).toEqual(["3"])
  })
})

describe("day view range and position", () => {
  it("shows at least 07:00-19:00 and widens for early and late bookings", () => {
    expect(range([])).toEqual({ start: 420, end: 1140 })
    expect(range([b("1", "a", "05:30:00", "06:30:00")]).start).toBe(300)
    expect(range([b("1", "a", "21:00:00", "22:30:00")]).end).toBe(1380)
  })
  it("a booking ending at midnight stretches the grid to 24:00", () => {
    expect(range([b("1", "a", "22:00:00", "00:00:00", "CONFIRMED", 120)]).end).toBe(1440)
  })
  it("places a booking by the minute", () => {
    expect(box(b("1", "a", "09:30:00", "10:30:00"), 420, 1140)).toEqual({ top: 150, height: 60 })
  })
  it("never draws a booking thinner than 24px", () => {
    expect(box(b("1", "a", "09:00:00", "09:10:00"), 420, 1140).height).toBe(24)
  })
  it("a booking that ends at midnight is drawn to the bottom, not backwards", () => {
    const x = box(b("1", "a", "22:00:00", "00:00:00", "CONFIRMED", 120), 420, 1440)
    expect(x.height).toBe(120)
  })
})

describe("day view lanes", () => {
  it("bookings that follow each other share one lane", () => {
    const l = lanes([b("1", "a", "09:00:00", "10:00:00"), b("2", "a", "10:00:00", "11:00:00")])
    expect(l.get("1")).toEqual({ lane: 0, of: 1 })
    expect(l.get("2")).toEqual({ lane: 0, of: 1 })
  })
  it("overlapping bookings sit side by side", () => {
    const l = lanes([b("1", "a", "09:00:00", "10:00:00"), b("2", "a", "09:30:00", "10:30:00"), b("3", "a", "12:00:00", "13:00:00")])
    expect(l.get("1")).toEqual({ lane: 0, of: 2 })
    expect(l.get("2")).toEqual({ lane: 1, of: 2 })
    expect(l.get("3")).toEqual({ lane: 0, of: 1 })
  })
})

describe("click on an empty slot", () => {
  it("turns a click into a half-hour start inside the grid", () => {
    expect(timeAtY(0, 420, 1140)).toBe("07:00")
    expect(timeAtY(89, 420, 1140)).toBe("08:00")
    expect(timeAtY(90, 420, 1140)).toBe("08:30")
    expect(timeAtY(99999, 420, 1140)).toBe("18:30")
  })
  it("round-trips the link", () => {
    const link = newBookingLink("2026-12-15", "11111111-1111-1111-1111-111111111111", "10:30")
    const back = readNewBooking(new URLSearchParams(link.split("?")[1]))
    expect(back).toEqual({ date: "2026-12-15", staffId: "11111111-1111-1111-1111-111111111111", time: "10:30" })
  })
  it("ignores a link that is not a real date or has junk in it", () => {
    expect(readNewBooking(new URLSearchParams("newDate=tomorrow"))).toBeNull()
    expect(readNewBooking(new URLSearchParams("newDate=2026-12-15&newStaff=<script>&newTime=x"))).toEqual({ date: "2026-12-15", staffId: "", time: "" })
  })
})

describe("day sheet", () => {
  it("asks for everyone or one person", () => {
    expect(sheetUrl("2026-12-15", null)).toBe("/api/v1/bookings/day-sheet.pdf?date=2026-12-15")
    expect(sheetUrl("2026-12-15", "abc-1")).toBe("/api/v1/bookings/day-sheet.pdf?date=2026-12-15&staffId=abc-1")
  })
  it("names the file for the person", () => {
    expect(sheetFileName("2026-12-15", null)).toBe("Day sheet 2026-12-15.pdf")
    expect(sheetFileName("2026-12-15", "Nomsa Khumalo")).toBe("Day sheet 2026-12-15 Nomsa Khumalo.pdf")
    expect(sheetFileName("2026-12-15", "Zoë/O'Neil: <1>")).toBe("Day sheet 2026-12-15 ZoëONeil 1.pdf")
  })
})

describe("dragging", () => {
  it("drags only waiting or confirmed bookings in a real person's column", () => {
    expect(canDrag("PENDING", "staff-1")).toBe(true)
    expect(canDrag("CONFIRMED", "staff-1")).toBe(true)
    for (const s of ["IN_PROGRESS", "COMPLETED", "CANCELLED", "NO_SHOW"]) expect(canDrag(s, "staff-1")).toBe(false)
    expect(canDrag("PENDING", NO_PERSON)).toBe(false)
  })
  it("drops to the nearest half hour, keeping the grab point", () => {
    // grid 07:00 to 19:00, one pixel a minute: pointer at 150px, grabbed 20px down the block -> 130px -> 07:00 + 130 min ~ 09:00 (rounds to 120 or 150)
    expect(dropStart(150, 20, 60, 420, 1140)).toBe("09:00")
    expect(dropStart(170, 20, 60, 420, 1140)).toBe("09:30")
  })
  it("never starts before the grid or lets the booking run past its end", () => {
    expect(dropStart(-50, 0, 60, 420, 1140)).toBe("07:00")
    expect(dropStart(5000, 0, 60, 420, 1140)).toBe("18:00")
    expect(dropStart(5000, 0, 45, 420, 1140)).toBe("18:00")
  })
  it("refuses a booking longer than the grid", () => {
    expect(dropStart(100, 0, 900, 420, 1140)).toBeNull()
    expect(dropStart(100, 0, 0, 420, 1140)).toBeNull()
  })
  it("asks plainly", () => { expect(moveQuestion("Thandi", "09:00:00", "10:30")).toBe("Move Thandi from 09:00 to 10:30?") })
})
