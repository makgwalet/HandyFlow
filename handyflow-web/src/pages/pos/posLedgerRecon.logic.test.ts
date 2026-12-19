import { describe, it, expect } from "vitest"
import { differenceText, headline, shiftTenderLines, shiftNote, shiftsFor, tendersFor, type Recon } from "./posLedgerRecon.logic"

const b = (code: string, label: string, notInLedger: boolean) =>
  ({ code, label, explanation: "", notInLedger, shifts: 1, salesCount: 1, salesTotal: 10, refundsCount: 0, refundsTotal: 0, net: 10 })

describe("headline", () => {
  it("says so when there are no sales", () => {
    expect(headline({ buckets: [], notInLedgerNet: 0 })).toBe("No sales in this period.")
  })
  it("never claims everything is fine, only that POS has no record of a gap", () => {
    expect(headline({ buckets: [b("POSTED", "In the ledger", false)], notInLedgerNet: 0 })).toMatch(/no record of takings missing/)
  })
  it("names what is not in the ledger and the amount", () => {
    const h = headline({ buckets: [b("POSTED", "In the ledger", false), b("FAILED", "Failed to post", true), b("NO_SHIFT", "Not in any shift", true)], notInLedgerNet: 475 })
    expect(h).toBe("failed to post, not in any shift: R475.00 net is not in the ledger.")
  })
})

describe("filters", () => {
  const r = {
    shifts: [{ id: "1", bucket: "FAILED" }, { id: "2", bucket: "POSTED" }],
    tenders: [{ bucket: "FAILED", tender: "CARD" }, { bucket: "POSTED", tender: "CASH" }],
  } as unknown as Recon
  it("picks the shifts and tenders of one bucket", () => {
    expect(shiftsFor(r, "FAILED").map((s) => s.id)).toEqual(["1"])
    expect(tendersFor(r, "POSTED").map((t) => t.tender)).toEqual(["CASH"])
    expect(shiftsFor(r, "NO_SHIFT")).toEqual([])
  })
})

describe("differences and confirmed journals", () => {
  it("says nothing when no shift differs", () => {
    expect(differenceText({ shiftsDiffering: 0, driftChecked: 3 })).toBeNull()
    expect(differenceText({})).toBeNull()
  })
  it("counts the shifts and says nothing was changed", () => {
    expect(differenceText({ shiftsDiffering: 1 })).toMatch(/^1 shift in the ledger now totals something different.*Nothing was changed/)
    expect(differenceText({ shiftsDiffering: 2 })).toMatch(/^2 shifts in the ledger now total/)
  })
  it("notes the journal number and the two totals", () => {
    expect(shiftNote({ confirmedEntry: "JE-7", differs: false })).toBe("Accounting has journal JE-7.")
    expect(shiftNote({ differs: true, postedTotal: 115, currentTotal: 230 })).toBe("Journal holds R115.00; the shift would post R230.00 now.")
    expect(shiftNote({ differs: null })).toBeNull()
  })
})

describe("shift tender lines", () => {
  it("lists each payment method with sales, refunds only when there are any, and net", () => {
    expect(shiftTenderLines({ tenders: [
      { tender: "CASH", salesCount: 2, salesTotal: 100, refundsCount: 0, refundsTotal: 0, net: 100 },
      { tender: "CARD", salesCount: 1, salesTotal: 50, refundsCount: 1, refundsTotal: 10, net: 40 }] }))
      .toEqual(["CASH: sales R100.00, net R100.00", "CARD: sales R50.00, refunds R10.00, net R40.00"])
  })
  it("is empty without tenders", () => { expect(shiftTenderLines({})).toEqual([]) })
})
