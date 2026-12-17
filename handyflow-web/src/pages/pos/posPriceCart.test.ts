import { describe, expect, it } from "vitest"
import { chooseTotals, priceCartBody, vatLabelFor } from "./posPriceCart"

describe("price cart", () => {
  it("sends only the lines", () => {
    expect(priceCartBody([{ catalogueItemId: "", itemName: "Mug", qty: 2, unitPrice: 10, discountPct: 0 }]))
      .toEqual({ items: [{ catalogueItemId: null, itemName: "Mug", qty: 2, unitPrice: 10, discountPct: 0 }] })
  })
  it("uses the server's totals when it has answered, and never mixes them with the local ones", () => {
    const local = { subtotal: 100, discount: 0, vat: 15, total: 115 }
    expect(chooseTotals(local, { subtotal: "100.00", discount: "0.00", vat: "0.00", total: "100.00" }))
      .toEqual({ subtotal: 100, discount: 0, vat: 0, total: 100, fromServer: true })
    expect(chooseTotals(local, null)).toEqual({ ...local, fromServer: false })
  })
  it("labels VAT with the server's label, or just VAT", () => {
    expect(vatLabelFor({ vatLabel: "VAT (0%)" })).toBe("VAT (0%)")
    expect(vatLabelFor(null)).toBe("VAT")
    expect(vatLabelFor({ vatLabel: null })).toBe("VAT")
  })
})
