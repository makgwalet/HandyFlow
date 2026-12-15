import { describe, expect, it } from "vitest"
import { barPercent, headline, hourLabel, pct, presets, rand, rangeError, weekdayName, type BookingReport } from "./report.logic"

describe("bookings report logic", () => {
  it("builds the quick ranges from local days", () => {
    const p = presets(new Date(2026, 11, 14))
    expect(p[0]).toMatchObject({ id: "month", from: "2026-12-01", to: "2026-12-31" })
    expect(p[1]).toMatchObject({ id: "last-month", from: "2026-11-01", to: "2026-11-30" })
    expect(p[2]).toMatchObject({ from: "2026-11-15", to: "2026-12-14" })
    expect(p[3]).toMatchObject({ from: "2026-09-16", to: "2026-12-14" })
    expect(presets(new Date(2026, 0, 10))[1]).toMatchObject({ from: "2025-12-01", to: "2025-12-31" })
  })
  it("checks the range like the server", () => {
    expect(rangeError("2026-12-01", "2026-12-31")).toBeNull()
    expect(rangeError("", "2026-12-31")).toBe("Choose the first and last day.")
    expect(rangeError("2026-12-02", "2026-12-01")).toBe("The last day cannot be before the first day.")
    expect(rangeError("2026-01-01", "2026-12-31")).toBeNull()
    expect(rangeError("2025-12-01", "2026-12-31")).toBe("Choose at most one year at a time.")
  })
  it("formats numbers, with a dash where there is nothing to show", () => {
    expect(pct(12.5)).toBe("12,5%")
    expect(pct(null)).toBe("–")
    expect(rand(null)).toBe("–")
    expect(rand(1234.5).replace(/\s/g, " ")).toMatch(/^R 1 234,50$/)
  })
  it("names days and hours, and sizes bars", () => {
    expect(weekdayName(1)).toBe("Monday")
    expect(weekdayName(7)).toBe("Sunday")
    expect(hourLabel(9)).toBe("09:00")
    expect(barPercent(0, 10)).toBe(0)
    expect(barPercent(10, 10)).toBe(100)
    expect(barPercent(1, 100)).toBe(3)
  })
  it("says what stands out in one sentence", () => {
    const r = { from: "", to: "", totals: { total: 5, pending: 0, confirmed: 1, inProgress: 0, completed: 2, cancelled: 1, noShow: 1, noShowPercent: 33.3, cancelledPercent: 20, revenue: 300, lostToNoShows: 900, averageSale: 150 },
      byService: [], byPerson: [], bySource: [], byWeekday: [], byHour: [], busiestWeekday: 1, busiestHour: 9 } as BookingReport
    expect(headline(r).replace(/\s/g, " ")).toBe("2 appointments done, R 300,00 earned, 1 no-show (33,3%) cost R 900,00, busiest day Monday.")
    expect(headline({ ...r, totals: { ...r.totals, total: 0 } })).toBe("")
  })
})
