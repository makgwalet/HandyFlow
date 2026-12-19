import { describe, it, expect } from "vitest"
import { hasMore, signedTotal, summaryLine } from "./posCustomerHistory.logic"

describe("posCustomerHistory", () => {
  it("knows when there are older rows", () => {
    expect(hasMore({ page: 0, size: 20, totalRows: 21 })).toBe(true)
    expect(hasMore({ page: 0, size: 20, totalRows: 20 })).toBe(false)
    expect(hasMore({ page: 1, size: 20, totalRows: 40 })).toBe(false)
  })
  it("shows a refund as money back", () => {
    expect(signedTotal({ kind: "SALE", totalAmount: "230.00" })).toBe(230)
    expect(signedTotal({ kind: "REFUND", totalAmount: 115 })).toBe(-115)
    expect(signedTotal({ kind: "REFUND", totalAmount: -115 })).toBe(-115)
  })
  it("words the counts", () => {
    expect(summaryLine({ salesCount: 1, refundsCount: 0 })).toBe("1 sale")
    expect(summaryLine({ salesCount: 3, refundsCount: 1 })).toBe("3 sales, 1 refund")
    expect(summaryLine({ salesCount: 0, refundsCount: 2 })).toBe("0 sales, 2 refunds")
  })
})
