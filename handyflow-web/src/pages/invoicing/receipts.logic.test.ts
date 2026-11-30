import { describe, it, expect } from "vitest"
import { isReceiptPage, methodLabel, receiptKindLabel, receiptQuery } from "./receipts.logic"

const f = (o: any = {}) => ({ kind: "ALL", q: "", from: "", to: "", unusedOnly: false, page: 0, sort: "receivedOn", asc: false, ...o })

describe("receipts list", () => {
  it("leaves empty filters out of the query", () => {
    expect(receiptQuery(f())).toBe("page=0&size=25&sort=receivedOn&asc=false")
  })
  it("sends the filters that are set", () => {
    const q = new URLSearchParams(receiptQuery(f({ kind: "PAYMENT", q: " RC-7 ", from: "2026-11-01", to: "2026-11-30", unusedOnly: true, page: 2, customerId: "c1" })))
    expect(q.get("kind")).toBe("PAYMENT"); expect(q.get("q")).toBe("RC-7"); expect(q.get("from")).toBe("2026-11-01"); expect(q.get("to")).toBe("2026-11-30")
    expect(q.get("unusedOnly")).toBe("true"); expect(q.get("page")).toBe("2"); expect(q.get("customerId")).toBe("c1")
  })
  it("words kinds and methods", () => {
    expect(receiptKindLabel("PAYMENT")).toBe("Payment")
    expect(receiptKindLabel("CREDIT_NOTE")).toMatch(/credit note/i)
    expect(receiptKindLabel("NEW")).toBe("Receipt")
    expect(methodLabel("EFT")).toBe("EFT")
    expect(methodLabel("MOBILE_MONEY")).toBe("Mobile money")
    expect(methodLabel(null)).toBe("—")
  })
  it("recognises a usable reply", () => {
    expect(isReceiptPage({ rows: [], total: 0, summary: { count: 0, received: 0, allocated: 0, unused: 0 } })).toBe(true)
    expect(isReceiptPage({ rows: [], total: 0 })).toBe(false)
    expect(isReceiptPage(null)).toBe(false)
    expect(isReceiptPage({ rows: {}, total: 1, summary: {} })).toBe(false)
  })
})
