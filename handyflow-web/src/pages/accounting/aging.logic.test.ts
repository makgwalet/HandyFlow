import { describe, expect, it } from "vitest"
import { agingCsv, agingErrorMessage, agingRows, type RawAgingReport } from "./aging.logic"

const ar: RawAgingReport = { asAt: "2026-11-29", current: 0, days1to30: 100, days31to60: 0, days61to90: 0, over90: 0, total: 100,
  lines: [{ invoiceId: "i1", invoiceNumber: "INV-1", customerName: null, dueDate: "2026-11-01", daysOverdue: 28, balance: 100, bucket: "1-30" }] }
const ap: RawAgingReport = { asAt: "2026-11-29", current: 50, days1to30: 0, days31to60: 0, days61to90: 0, over90: 0, total: 50,
  lines: [{ billId: "b1", billNumber: "BILL-9", supplierName: "Acme, Ltd", dueDate: "2026-12-10", daysOverdue: 0, balance: 50, bucket: "CURRENT" }] }

describe("agingRows", () => {
  it("maps receivables and falls back to a walk-in client", () => {
    expect(agingRows("AR", ar)).toEqual([{ id: "i1", reference: "INV-1", party: "Walk-in client", dueDate: "2026-11-01", daysOverdue: 28, balance: 100, bucket: "1-30" }])
  })
  it("maps payables to the same shape", () => {
    expect(agingRows("AP", ap)).toEqual([{ id: "b1", reference: "BILL-9", party: "Acme, Ltd", dueDate: "2026-12-10", daysOverdue: 0, balance: 50, bucket: "CURRENT" }])
  })
  it("is empty without a report", () => { expect(agingRows("AP", undefined)).toEqual([]) })
})

describe("agingCsv", () => {
  it("has a title, a header, the rows and a total", () => {
    const rows = agingCsv("AP", ap)
    expect(rows[0]).toEqual(["AP Aging Report", "2026-11-29"])
    expect(rows[1]).toEqual(["Bill", "Supplier", "Due date", "Days overdue", "Balance", "Bucket"])
    expect(rows[2]).toEqual(["BILL-9", "Acme, Ltd", "2026-12-10", 0, 50, "CURRENT"])
    expect(rows[rows.length - 1]).toEqual(["Total", "", "", "", 50, ""])
  })
})

describe("agingErrorMessage", () => {
  it("explains a refusal on payables", () => { expect(agingErrorMessage("AP", 403)).toMatch(/AP read access/) })
  it("is generic otherwise", () => {
    expect(agingErrorMessage("AP", 500)).toBe("Failed to load the payables aging report")
    expect(agingErrorMessage("AR", 403)).toBe("Failed to load the receivables aging report")
  })
})
