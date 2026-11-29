import { describe, expect, it } from "vitest"
import { canApprove, categoryLabel, expired, previewSummary, reasonProblem, resultSummary, type RepairPreview } from "./invoiceRepair.logic"

const preview = (o: Partial<RepairPreview> = {}): RepairPreview => ({ booksLockedThrough: null, count: 3, total: 345,
  counts: { originalDate: 2, priorPeriodCorrection: 1, unpostable: 0 }, items: [], ...o })

describe("invoice repair logic", () => {
  it("needs a reason of ten characters, trimmed", () => {
    expect(reasonProblem("short")).toContain("at least 10")
    expect(reasonProblem("   123456789   ")).not.toBeNull()
    expect(reasonProblem("Posting failed in October")).toBeNull()
  })
  it("says what the repair would do", () => {
    expect(previewSummary(preview())).toBe("3 issued invoices have no journal. If approved: 2 on the original invoice date, 1 today as prior-period corrections.")
    expect(previewSummary(preview({ count: 1, counts: { originalDate: 0, priorPeriodCorrection: 0, unpostable: 1 } }))).toContain("1 issued invoice has no journal")
    expect(previewSummary(preview({ count: 0 }))).toContain("Every issued invoice")
  })
  it("cannot approve with nothing postable or without a reason", () => {
    expect(canApprove(undefined, "a good enough reason")).toBe(false)
    expect(canApprove(preview(), "short")).toBe(false)
    expect(canApprove(preview(), "a good enough reason")).toBe(true)
    expect(canApprove(preview({ count: 1, counts: { originalDate: 0, priorPeriodCorrection: 0, unpostable: 1 } }), "a good enough reason")).toBe(false)
  })
  it("labels categories and results", () => {
    expect(categoryLabel("UNPOSTABLE")).toContain("locked")
    expect(categoryLabel("ORIGINAL_DATE")).toContain("invoice date")
    expect(resultSummary({ posted: 3, skipped: 0, notes: [] })).toBe("3 posted.")
    expect(resultSummary({ posted: 2, skipped: 1, notes: [] })).toBe("2 posted, 1 skipped.")
  })
  it("knows when an approval has expired", () => {
    const a = { id: "a", previewHash: "h", count: 1, expiresAt: "2026-11-30T10:00:00Z" }
    expect(expired(a, new Date("2026-11-30T09:59:59Z"))).toBe(false)
    expect(expired(a, new Date("2026-11-30T10:00:00Z"))).toBe(true)
  })
})
