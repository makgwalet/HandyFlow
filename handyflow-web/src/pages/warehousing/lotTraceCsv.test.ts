import { describe, it, expect } from "vitest"
import { csvCell, lotTraceCsv } from "./lotTraceCsv"
import type { Trace } from "./WhseLotTrace"

const trace = (over: Partial<Trace> = {}): Trace => ({
  lot: { id: "l1", clientName: "Acme, Ltd", sku: "SKU1", description: 'Syrup "forte"', lotNumber: "LOT-9", expiryDate: "2027-01-31", blocked: true, blockedReason: "supplier recall" },
  summary: { received: 100, returnedIn: 0, shipped: 30, otherNet: 0, onHandNow: 70, allocatedNow: 0, ledgerBalances: true },
  positions: [{ inventoryId: "p1", locationCode: "A-01", status: "AVAILABLE", qtyOnHand: 70, qtyAllocated: 0 }],
  movements: [{ at: "2026-12-13T08:00:00Z", type: "PICK", qtyChange: -30, status: "AVAILABLE", referenceNumber: "ORD-1", locationCode: "A-01" }],
  orders: [{ orderId: "o1", orderReference: "ORD-1", shipToName: "Pharmacy One", orderStatus: "SHIPPED", shippedDate: "2026-12-10", carrier: "CourierX", trackingNumber: "TRK1", allocationStatus: "SHIPPED", qty: 30, locationCode: "A-01" }],
  truncated: false, ...over,
})

describe("lot trace CSV", () => {
  it("quotes commas, quotes and line breaks", () => {
    expect(csvCell("Acme, Ltd")).toBe('"Acme, Ltd"')
    expect(csvCell('say "hi"')).toBe('"say ""hi"""')
    expect(csvCell("a\nb")).toBe('"a\nb"')
    expect(csvCell(null)).toBe("")
  })

  it("defuses cells a spreadsheet would run as a formula, but keeps real negative numbers", () => {
    expect(csvCell("=HYPERLINK(\"x\")")).toBe("\"'=HYPERLINK(\"\"x\"\")\"")
    expect(csvCell("+27 82 000")).toBe("'+27 82 000")
    expect(csvCell("@cmd")).toBe("'@cmd")
    expect(csvCell("-cmd")).toBe("'-cmd")
    expect(csvCell(-30)).toBe("-30")
  })

  it("holds the customer, the order and the movement", () => {
    const csv = lotTraceCsv(trace())
    expect(csv).toContain("Pharmacy One")
    expect(csv).toContain("ORD-1,Pharmacy One,SHIPPED,2026-12-10,CourierX,TRK1,SHIPPED,30,A-01")
    expect(csv).toContain("2026-12-13T08:00:00Z,PICK,-30,AVAILABLE,ORD-1,A-01")
    expect(csv).toContain('"Acme, Ltd"')
    expect(csv).not.toContain("WARNING")
  })

  it("says in the file when it is cut short or does not balance", () => {
    const csv = lotTraceCsv(trace({ truncated: true, summary: { received: 1, returnedIn: 0, shipped: 0, otherNet: 0, onHandNow: 2, allocatedNow: 0, ledgerBalances: false } }))
    expect(csv).toContain("History was cut short; this file is not complete")
    expect(csv).toContain("Movements do not add up to what is on hand")
  })

  it("never writes an id number or contact detail field (the trace has none)", () => {
    const csv = lotTraceCsv(trace())
    expect(/\b\d{13}\b/.test(csv)).toBe(false)
  })
})
