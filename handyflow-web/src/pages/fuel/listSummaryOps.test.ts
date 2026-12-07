import { describe, it, expect } from "vitest"
import { asDispatchSummary, asReceiptSummary, saMonth, truncationNote } from "./listSummaryOps"

describe("list summaries", () => {
  it("accepts a real dispatch summary and refuses generic answers", () => {
    expect(asDispatchSummary({ month: "2026-12", count: 3, reversedCount: 1, litres: "450.5", uniqueRecipients: 2 })).toEqual({ month: "2026-12", count: 3, reversedCount: 1, litres: 450.5, uniqueRecipients: 2 })
    expect(asDispatchSummary({ data: [] })).toBeNull()
    expect(asDispatchSummary(null)).toBeNull()
  })
  it("accepts a real receipt summary and refuses generic answers", () => {
    expect(asReceiptSummary({ count: 2, reversedCount: 0, litres: 5000, cost: 110000 })).toEqual({ count: 2, reversedCount: 0, litres: 5000, cost: 110000 })
    expect(asReceiptSummary([])).toBeNull()
  })
  it("puts a late-evening UTC instant in the next South African day, and month", () => {
    expect(saMonth("2026-11-30T22:30:00Z")).toBe("2026-12")   // 00:30 on 1 Dec in South Africa
    expect(saMonth("2026-12-15T10:00:00Z")).toBe("2026-12")
    expect(saMonth(null)).toBe("")
    expect(saMonth("nonsense")).toBe("")
  })
  it("says when the list is shorter than the real count, and only then", () => {
    expect(truncationNote(200, 650, "dispatches this month")).toBe("Showing the latest 200 of 650 dispatches this month. The totals above count all 650.")
    expect(truncationNote(200, 200, "dispatches this month")).toBeNull()
    expect(truncationNote(12, 10, "receipts")).toBeNull()
  })
})
