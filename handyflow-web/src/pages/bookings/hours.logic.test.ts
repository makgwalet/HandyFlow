import { describe, it, expect } from "vitest"
import { addDaysTo, blockError, copyTargets, END_TIMES, hoursError, localDate, mondayOf, sendEnd, showTime, START_TIMES, weekSummary } from "./hours.logic"

describe("bookings dates", () => {
  it("uses the local calendar day, not the UTC day", () => {
    expect(localDate(new Date(2026, 11, 14, 0, 30))).toBe("2026-12-14")
    expect(localDate(new Date(2026, 11, 14, 23, 59))).toBe("2026-12-14")
  })
  it("moves dates across month and year ends", () => {
    expect(addDaysTo("2026-12-31", 1)).toBe("2027-01-01")
    expect(addDaysTo("2026-03-01", -1)).toBe("2026-02-28")
  })
  it("finds the Monday of a week, with Sunday belonging to the week before", () => {
    expect(mondayOf("2026-12-14")).toBe("2026-12-14")
    expect(mondayOf("2026-12-16")).toBe("2026-12-14")
    expect(mondayOf("2026-12-20")).toBe("2026-12-14")
    expect(mondayOf("2026-12-21")).toBe("2026-12-21")
  })
})

describe("hours", () => {
  it("offers every half hour of the day, ending at 24:00", () => {
    expect(START_TIMES[0]).toBe("00:00")
    expect(START_TIMES[START_TIMES.length - 1]).toBe("23:30")
    expect(END_TIMES[0]).toBe("00:30")
    expect(END_TIMES[END_TIMES.length - 1]).toBe("24:00")
  })
  it("accepts a night shift that ends at midnight and rejects backwards times", () => {
    expect(hoursError("18:00", "24:00")).toBeNull()
    expect(hoursError("00:00", "24:00")).toBeNull()
    expect(hoursError("17:00", "08:00")).not.toBeNull()
    expect(hoursError("09:00", "09:00")).not.toBeNull()
    expect(hoursError("", "09:00")).not.toBeNull()
  })
  it("sends midnight as 00:00 and shows it as 24:00", () => {
    expect(sendEnd("24:00")).toBe("00:00")
    expect(sendEnd("17:00")).toBe("17:00")
    expect(showTime("00:00:00", true)).toBe("24:00")
    expect(showTime("00:00:00")).toBe("00:00")
    expect(showTime("08:30:00")).toBe("08:30")
  })
  it("lists the week Monday first with days off as null", () => {
    const rows = [{ id: "a", staffId: null, dayOfWeek: 0, startTime: "09:00", endTime: "13:00" }, { id: "b", staffId: null, dayOfWeek: 1, startTime: "08:00", endTime: "17:00" }]
    const w = weekSummary(rows)
    expect(w.map(x => x.day.short)).toEqual(["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"])
    expect(w[0].row?.id).toBe("b")
    expect(w[1].row).toBeNull()
    expect(w[6].row?.id).toBe("a")
  })
  it("never copies a day onto itself", () => {
    expect(copyTargets(1, [1, 2, 3, 4, 5])).toEqual([2, 3, 4, 5])
  })
})

describe("blocks", () => {
  it("needs a date that is not in the past", () => {
    expect(blockError("", "", "", "2026-12-14")).not.toBeNull()
    expect(blockError("2026-12-13", "", "", "2026-12-14")).not.toBeNull()
    expect(blockError("2026-12-14", "", "", "2026-12-14")).toBeNull()
  })
  it("wants both times or neither", () => {
    expect(blockError("2026-12-15", "12:00", "", "2026-12-14")).not.toBeNull()
    expect(blockError("2026-12-15", "", "13:00", "2026-12-14")).not.toBeNull()
    expect(blockError("2026-12-15", "12:00", "13:00", "2026-12-14")).toBeNull()
    expect(blockError("2026-12-15", "13:00", "12:00", "2026-12-14")).not.toBeNull()
  })
})
