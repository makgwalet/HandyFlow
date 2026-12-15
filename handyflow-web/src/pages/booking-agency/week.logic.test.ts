import { describe, expect, it } from "vitest"
import { dayWindow, layoutLanes, resourceAt, weekProblem } from "./week.logic"
import type { BookAgencyBooking, BookAgencyResource, Closure, WeeklyHours } from "../../types/bookingAgency.types"

const bk = (id: string, start: string, end: string, resourceId = "r1", status = "CONFIRMED"): BookAgencyBooking => ({
  id, bookingNumber: id, clientId: "c", resourceId, resourceName: resourceId, offeringId: "o", offeringName: "Cut", customerName: id, customerPhone: null, customerEmail: null,
  startDatetime: `2026-12-15T${start}:00`, endDatetime: `2026-12-15T${end}:00`, status, notes: null,
} as unknown as BookAgencyBooking)

const res = (id: string, start = "09:00", end = "17:00"): BookAgencyResource => ({ id, clientId: "c", name: id, roleDescription: null, workingHoursStart: `${start}:00`, workingHoursEnd: `${end}:00`, active: true } as unknown as BookAgencyResource)
const closure = (over: Partial<Closure>): Closure => ({ id: "x", clientId: "c", resourceId: null, dateFrom: "2026-12-15", dateTo: "2026-12-15", reason: "Public holiday", ...over } as unknown as Closure)
const NOHOURS: Record<string, WeeklyHours> = {}

describe("side by side bookings", () => {
  it("gives a lone booking the full width", () => {
    expect(layoutLanes([bk("a", "09:00", "10:00")])).toEqual([{ booking: expect.anything(), lane: 0, lanes: 1 }])
  })
  it("puts two overlapping bookings in two lanes", () => {
    const p = layoutLanes([bk("a", "09:00", "10:00"), bk("b", "09:30", "10:30", "r2")])
    expect(p.map(x => [x.booking.id, x.lane, x.lanes])).toEqual([["a", 0, 2], ["b", 1, 2]])
  })
  it("treats back-to-back bookings as not overlapping", () => {
    const p = layoutLanes([bk("a", "09:00", "10:00"), bk("b", "10:00", "11:00")])
    expect(p.every(x => x.lanes === 1)).toBe(true)
  })
  it("reuses a lane that has become free and keeps a chain the same width", () => {
    const p = layoutLanes([bk("a", "09:00", "10:00"), bk("b", "09:30", "11:00"), bk("c", "10:00", "10:30")])
    expect(p.map(x => [x.booking.id, x.lane, x.lanes])).toEqual([["a", 0, 2], ["b", 1, 2], ["c", 0, 2]])
  })
  it("starts a new group after a gap", () => {
    const p = layoutLanes([bk("a", "09:00", "10:00"), bk("b", "09:30", "10:00", "r2"), bk("c", "13:00", "14:00")])
    expect(p.find(x => x.booking.id === "c")).toMatchObject({ lane: 0, lanes: 1 })
  })
  it("gives a very short booking 15 minutes of room", () => {
    const p = layoutLanes([bk("a", "09:00", "09:05"), bk("b", "09:10", "09:40", "r2")])
    expect(p.every(x => x.lanes === 2)).toBe(true)
  })
})

describe("when the diary is open", () => {
  const people = [res("r1", "09:00", "13:00"), res("r2", "11:00", "17:00")]
  it("shows one person's own hours", () => {
    expect(dayWindow(people, NOHOURS, [], "2026-12-15", "r1").win).toMatchObject({ open: 540, close: 780 })
  })
  it("shows the whole stretch for everyone", () => {
    expect(dayWindow(people, NOHOURS, [], "2026-12-15", null).win).toMatchObject({ open: 540, close: 1020, breakStart: null })
  })
  it("is closed when the whole business is", () => {
    const d = dayWindow(people, NOHOURS, [closure({})], "2026-12-15", null)
    expect(d.win).toBeNull(); expect(d.closure?.reason).toBe("Public holiday")
  })
  it("ignores one person's day off when someone else works", () => {
    const d = dayWindow(people, NOHOURS, [closure({ resourceId: "r1" })], "2026-12-15", null)
    expect(d.win).toMatchObject({ open: 660, close: 1020 })
  })
  it("is closed when every person is off", () => {
    const d = dayWindow(people, NOHOURS, [closure({ resourceId: "r1" }), closure({ resourceId: "r2" })], "2026-12-15", null)
    expect(d.win).toBeNull(); expect(d.closure).not.toBeNull()
  })
})

describe("clicking a free spot", () => {
  const people = [res("r1", "09:00", "13:00"), res("r2", "11:00", "17:00")]
  const day = dayWindow(people, NOHOURS, [], "2026-12-15", null)
  it("refuses the past, closed days and times outside hours", () => {
    expect(weekProblem(day, 600, true, "Everyone is")).toBe("That time has already passed.")
    expect(weekProblem(dayWindow(people, NOHOURS, [closure({})], "2026-12-15", null), 600, false, "Everyone is")).toBe("Everyone is closed: Public holiday.")
    expect(weekProblem(day, 300, false, "Everyone is")).toBe("Open 09:00 to 17:00 on this day.")
    expect(weekProblem(day, 600, false, "Everyone is")).toBeNull()
  })
  it("picks the only person working at that time", () => {
    expect(resourceAt(people, NOHOURS, [], "2026-12-15", 10 * 60, null, [])).toBe("r1")
    expect(resourceAt(people, NOHOURS, [], "2026-12-15", 15 * 60, null, [])).toBe("r2")
  })
  it("picks the least busy of those working", () => {
    expect(resourceAt(people, NOHOURS, [], "2026-12-15", 12 * 60, null, [bk("a", "09:00", "10:00", "r1"), bk("b", "09:00", "10:00", "r1"), bk("c", "11:00", "12:00", "r2")])).toBe("r2")
  })
  it("uses the chosen person and says nobody when they are off", () => {
    expect(resourceAt(people, NOHOURS, [], "2026-12-15", 12 * 60, "r1", [])).toBe("r1")
    expect(resourceAt(people, NOHOURS, [], "2026-12-15", 15 * 60, "r1", [])).toBeNull()
    expect(resourceAt(people, NOHOURS, [closure({ resourceId: "r1" })], "2026-12-15", 10 * 60, "r1", [])).toBeNull()
  })
})
