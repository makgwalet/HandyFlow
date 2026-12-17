import { describe, it, expect } from "vitest"
import { headline, shiftsFor, tendersFor, type Recon } from "./posLedgerRecon"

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
