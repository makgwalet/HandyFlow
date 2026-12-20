import { describe, it, expect } from "vitest"
import { slipHtml, esc } from "./posPrint"

describe("till slip", () => {
  it("escapes everything a person can type", () => {
    const html = slipHtml({ tenantName: "A&B <Shop>", transactionNumber: "T1", items: [{ itemName: "<img src=x onerror=alert(1)>", qty: 1, lineTotal: 10 }], customerName: "\"Bob\"", cashierName: "O'Neil", paymentMethod: "CASH", totalAmount: 10 })
    expect(html).not.toContain("<img")
    expect(html).toContain("&lt;img")
    expect(html).toContain("A&amp;B &lt;Shop&gt;")
    expect(html).toContain("&quot;Bob&quot;")
    expect(html).toContain("O&#39;Neil")
  })

  it("shows money to the cent and leaves out empty lines", () => {
    const html = slipHtml({ transactionNumber: "T2", items: [{ itemName: "Tea", qty: 2, lineTotal: 23.5 }], subtotal: 20.43, vatAmount: 3.07, totalAmount: 23.5, paymentMethod: "CARD", discountAmount: 0, changeGiven: 0 })
    expect(html).toContain("R23.50")
    expect(html).not.toContain("Discount")
    expect(html).not.toContain("Change")
    expect(html).not.toContain("Customer:")
  })

  it("shows discount and change when there are some", () => {
    const html = slipHtml({ transactionNumber: "T3", discountAmount: 5, changeGiven: 12.5, totalAmount: 1, items: [] })
    expect(html).toContain("-R5.00")
    expect(html).toContain("R12.50")
  })

  it("esc handles nothing", () => { expect(esc(null)).toBe(""); expect(esc(undefined)).toBe("") })
})
