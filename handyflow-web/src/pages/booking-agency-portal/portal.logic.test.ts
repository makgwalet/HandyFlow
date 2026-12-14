import { describe, expect, it } from "vitest"
import { busiestDay, dayBookings, dayLabel, daysLate, hourLabel, owing, shiftDay, shiftMonth, timeRange } from "./portal.logic"
import type { PortalBooking, PortalInvoice } from "../../types/bookingAgencyPortal.types"

const b = (status: string, start: string): PortalBooking => ({ id: start + status, bookingNumber: "BK1", resourceName: "N", offeringName: "Cut", customerName: "T", customerPhone: null, customerEmail: null,
  startDatetime: start, endDatetime: start.slice(0, 11) + "10:30:00", status, notes: null, cancelReason: null })
const inv = (status: string, balance: number) => ({ id: status, status, balance } as PortalInvoice)

describe("portal logic", () => {
  it("moves days and months across boundaries", () => {
    expect(shiftDay("2026-12-31", 1)).toBe("2027-01-01")
    expect(shiftDay("2026-03-01", -1)).toBe("2026-02-28")
    expect(shiftMonth("2026-12", 1)).toBe("2027-01")
    expect(shiftMonth("2026-01", -1)).toBe("2025-12")
  })
  it("names today, tomorrow and yesterday", () => {
    expect(dayLabel("2026-12-13", "2026-12-13")).toBe("Today")
    expect(dayLabel("2026-12-14", "2026-12-13")).toBe("Tomorrow")
    expect(dayLabel("2026-12-12", "2026-12-13")).toBe("Yesterday")
  })
  it("keeps one day's bookings in time order with cancelled last", () => {
    const rows = dayBookings([b("CANCELLED", "2026-12-14T09:00:00"), b("CONFIRMED", "2026-12-14T11:00:00"), b("CONFIRMED", "2026-12-14T10:00:00"), b("CONFIRMED", "2026-12-15T08:00:00")], "2026-12-14")
    expect(rows.map(r => r.startDatetime.slice(11, 16))).toEqual(["10:00", "11:00", "09:00"])
  })
  it("shows the booking time range", () => { expect(timeRange(b("CONFIRMED", "2026-12-14T10:00:00"))).toBe("10:00 to 10:30") })
  it("adds up only what is really owed", () => {
    expect(owing([inv("SENT", 100), inv("PARTIAL", 50), inv("PAID", 0), inv("VOID", 999), inv("DRAFT", 5)])).toBe(150)
  })
  it("counts days late", () => {
    expect(daysLate("2026-12-08", "2026-12-13")).toBe(5)
    expect(daysLate("2026-12-20", "2026-12-13")).toBe(-7)
  })
  it("names the busiest day and hour", () => {
    expect(busiestDay({ byWeekday: [0, 3, 1, 0, 0, 0, 0] } as never)).toBe("Tuesday")
    expect(busiestDay({ byWeekday: [0, 0, 0, 0, 0, 0, 0] } as never)).toBeNull()
    expect(hourLabel(23)).toBe("23:00 to 00:00")
    expect(hourLabel(null)).toBe("-")
  })
})
