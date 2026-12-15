import { describe, expect, it } from "vitest"
import { earlier, historyKey, phoneKey, summary, tally, type HistoryBooking } from "./history.logic"

const b = (o: Partial<HistoryBooking> & { id: string }): HistoryBooking => ({ bookingDate: "2026-12-01", startTime: "09:00", status: "COMPLETED", ...o })

describe("history key", () => {
  it("prefers the email", () => { expect(historyKey({ clientEmail: " a@b.co ", clientPhone: "0821234567" })).toBe("a@b.co") })
  it("falls back to the last nine digits", () => { expect(historyKey({ clientEmail: "", clientPhone: "+27 82 123 4567" })).toBe("821234567") })
  it("is null when nothing is usable", () => { expect(historyKey({ clientEmail: null, clientPhone: "123" })).toBeNull() })
  it("matches 082 and +27 forms", () => { expect(phoneKey("082 123 4567")).toBe(phoneKey("+27821234567")) })
})

describe("earlier bookings", () => {
  const cur = b({ id: "c", clientEmail: "Thandi@x.co", clientPhone: "0821234567" })
  it("drops the current booking and strangers, newest first", () => {
    const found = [
      b({ id: "c", clientEmail: "thandi@x.co" }),
      b({ id: "1", clientEmail: "THANDI@x.co", bookingDate: "2026-11-01" }),
      b({ id: "2", clientPhone: "+27821234567", bookingDate: "2026-12-02" }),
      b({ id: "3", clientEmail: "other@x.co", clientPhone: "0839999999" }),
    ]
    expect(earlier(cur, found).map(x => x.id)).toEqual(["2", "1"])
  })
  it("matches nothing when the current booking has no email or phone", () => {
    expect(earlier(b({ id: "c" }), [b({ id: "1", clientEmail: "a@b.co" })])).toEqual([])
  })
})

describe("tally", () => {
  it("counts by outcome", () => {
    const t = tally([{ status: "COMPLETED" }, { status: "COMPLETED" }, { status: "NO_SHOW" }, { status: "CANCELLED" }, { status: "PENDING" }])
    expect(t).toEqual({ visits: 2, noShows: 1, cancelled: 1, open: 1 })
    expect(summary(t)).toBe("2 visits, 1 no-show, 1 cancelled, 1 coming up or under way")
  })
  it("says so when there is nothing", () => { expect(summary(tally([]))).toBe("No other bookings.") })
})
