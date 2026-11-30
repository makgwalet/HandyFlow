import { describe, expect, it } from "vitest"
import {
  DEFAULT_TREATMENT, blankLine, canEditDraft, canEmailInvoice, documentTotals, emptyForm, formErrors, formFromDocument, lineCentsOf, lineError,
  lineTotalOf, toCents, toPayload, vatCentsOf, vatForCatalogue, type DocumentForm, type EditorLine,
} from "./document.logic"

const T = DEFAULT_TREATMENT
const line = (quantity: string, unitPrice: string, vat: EditorLine["vat"] = "standard"): EditorLine => ({ ...blankLine(), description: "Item", quantity, unitPrice, vat })
const form = (over: Partial<DocumentForm> = {}): DocumentForm => ({ ...emptyForm(), customerId: "c1", title: "Job", lines: [line("1", "100")], ...over })

describe("cents arithmetic (the same golden figures as DocumentRulesTest.java)", () => {
  it("rounds each line half up to the cent, and its VAT too", () => {
    expect(lineTotalOf(line("3", "33.33"))).toBe(99.99)
    expect(vatCentsOf(9999, 15)).toBe(1500)           // 14.9985
    expect(lineTotalOf(line("0.5", "0.03"))).toBe(0.02) // 0.015 rounds up
    expect(vatCentsOf(5, 15)).toBe(1)                  // 0.0075 rounds up
    expect(lineCentsOf(150, 100)).toBe(150)
  })
  it("works the VAT out line by line, not on the whole document", () => {
    const t = documentTotals([line("1", "0.10"), line("1", "0.10"), line("1", "0.10")], T)
    expect(t).toEqual({ subtotal: 0.3, vat: 0.06, total: 0.36 })
  })
  it("totals a mixed document", () => {
    const t = documentTotals([line("2", "100"), line("1", "50", "zero"), line("3", "33.33")], T)
    expect(t).toEqual({ subtotal: 349.99, vat: 45, total: 394.99 })
  })
  it("charges no VAT when the company is not registered, whatever the line says", () => {
    expect(documentTotals([line("2", "100")], { registered: false, ratePercent: 15 })).toEqual({ subtotal: 200, vat: 0, total: 200 })
  })
  it("uses the company's rate when it is not 15%", () => {
    expect(documentTotals([line("1", "100")], { registered: true, ratePercent: 14 }).vat).toBe(14)
  })
  it("ignores a line that cannot be read yet", () => {
    expect(documentTotals([line("", "10"), line("1", "abc"), line("1", "10")], T).subtotal).toBe(10)
  })
})

describe("reading numbers", () => {
  it("accepts up to two decimals and nothing else", () => {
    expect(toCents("33.33")).toBe(3333)
    expect(toCents("10")).toBe(1000)
    expect(toCents(" 1.5 ")).toBe(150)
    expect(toCents("1.005")).toBeNull()
    expect(toCents("-1")).toBeNull()
    expect(toCents("")).toBeNull()
    expect(toCents("1e3")).toBeNull()
  })
})

describe("line and form problems", () => {
  it("names the first problem line", () => {
    expect(lineError({ ...line("1", "1"), description: " " }, 0)).toBe("Line 1 needs a description")
    expect(lineError(line("0", "1"), 1)).toBe("Line 2 needs a quantity above zero")
    expect(lineError(line("1", "1.001"), 0)).toContain("unit price")
    expect(lineError({ ...line("1", "1"), unit: "" }, 0)).toContain("needs a unit")
    expect(lineError({ ...line("1", "1"), description: "x".repeat(501) }, 0)).toContain("500")
    expect(lineError(line("1", "0"), 0)).toBeNull()
  })
  it("needs a client, a title and a line", () => {
    expect(formErrors("quote", form())).toEqual({})
    expect(formErrors("quote", form({ customerId: "" })).customerId).toBeDefined()
    expect(formErrors("invoice", form({ title: " " })).title).toBe("Invoice title is required")
    expect(formErrors("invoice", form({ customerReference: "x".repeat(101) })).customerReference).toBeDefined()
    expect(formErrors("invoice", form({ customerReference: "PO 1" })).customerReference).toBeUndefined()
    expect(formErrors("quote", form({ title: "t".repeat(256) })).title).toContain("255")
    expect(formErrors("quote", form({ lines: [] })).lines).toBe("Add at least one line item")
    expect(formErrors("quote", form({ lines: [line("1", "1"), line("x", "1")] })).lines).toContain("Line 2")
  })
  it("checks a walk-in client's details", () => {
    const w = form({ clientType: "walkin", customerId: "", walkinName: "" })
    expect(formErrors("quote", w).walkinName).toBeDefined()
    expect(formErrors("quote", { ...w, walkinName: "Joe", walkinEmail: "nope" }).walkinEmail).toBeDefined()
    expect(formErrors("quote", { ...w, walkinName: "Joe", walkinPhone: "123" }).walkinPhone).toBeDefined()
    expect(formErrors("quote", { ...w, walkinName: "Joe", walkinEmail: "j@x.co", walkinPhone: "+27 82 000 0000" })).toEqual({})
  })
})

describe("the body sent to the server", () => {
  it("sends the header and every line in one body", () => {
    const body = toPayload(form({ notes: " Pay in 30 days ", customerReference: " PO 1 ", lines: [line("2", "10.50"), line("1", "5", "zero")] }), T)
    expect(body).toMatchObject({ customerId: "c1", title: "Job", notes: "Pay in 30 days", customerReference: "PO 1" })
    expect(body.lines).toEqual([
      { catalogueItemId: undefined, description: "Item", unit: "Each", quantity: 2, unitPrice: 10.5, vatRate: 15 },
      { catalogueItemId: undefined, description: "Item", unit: "Each", quantity: 1, unitPrice: 5, vatRate: 0 },
    ])
  })
  it("sends no VAT when the company is not registered", () => {
    expect(toPayload(form(), { registered: false, ratePercent: 15 }).lines[0].vatRate).toBe(0)
  })
  it("sends walk-in details and no customer id", () => {
    const body = toPayload(form({ clientType: "walkin", customerId: "c1", walkinName: " Joe ", walkinEmail: "", walkinPhone: " +27 82 000 0000 " }), T)
    expect(body.customerId).toBeUndefined()
    expect(body).toMatchObject({ walkinClientName: "Joe", walkinClientPhone: "+27 82 000 0000" })
    expect(body.walkinClientEmail).toBeUndefined()
    expect(body.walkinClientAddress).toBeUndefined()
  })
  it("sends a walk-in's address on an invoice, trimmed, and never on a quote or for an existing customer", () => {
    const walkin = form({ clientType: "walkin", walkinName: "Joe", walkinAddress: " 12 Main Road\nSandton " })
    expect(toPayload(walkin, T).walkinClientAddress).toBe("12 Main Road\nSandton")
    expect(toPayload(walkin, T, "invoice").walkinClientAddress).toBe("12 Main Road\nSandton")
    expect(toPayload(walkin, T, "quote").walkinClientAddress).toBeUndefined()
    expect(toPayload(form({ walkinAddress: "x" }), T).walkinClientAddress).toBeUndefined()
  })
  it("refuses an address that is too long", () => {
    const f = form({ clientType: "walkin", walkinName: "Joe", walkinAddress: "x".repeat(501) })
    expect(formErrors("invoice", f).walkinAddress).toBeDefined()
    expect(formErrors("quote", f).walkinAddress).toBeUndefined()
    expect(formErrors("invoice", { ...f, walkinAddress: "x".repeat(500) }).walkinAddress).toBeUndefined()
  })
  it("loads a saved walk-in address into the form", () => {
    expect(formFromDocument({ customerId: null, walkinClientName: "Joe", walkinClientAddress: "12 Main Road", lineItems: [] }).walkinAddress).toBe("12 Main Road")
    expect(formFromDocument({ customerId: null, walkinClientName: "Joe", lineItems: [] }).walkinAddress).toBe("")
  })
})

describe("editing a saved draft", () => {
  it("fills the form from the saved document", () => {
    const f = formFromDocument({
      customerId: null, walkinClientName: "Joe", walkinClientEmail: "j@x.co", title: "Gate", notes: "n",
      lineItems: [{ catalogueItemId: "k1", description: "Gate", unit: "each", quantity: 2, unitPrice: 100, vatRate: 15 }, { description: "Haul", quantity: 1, unitPrice: 10, vatRate: 0 }],
    })
    expect(f).toMatchObject({ clientType: "walkin", walkinName: "Joe", walkinEmail: "j@x.co", title: "Gate", notes: "n" })
    expect(f.lines.map(l => [l.catalogueItemId, l.quantity, l.unitPrice, l.vat])).toEqual([["k1", "2", "100", "standard"], [undefined, "1", "10", "zero"]])
    expect(formFromDocument({ customerId: "c9" }).clientType).toBe("existing")
  })
  it("gives each line its own key", () => {
    const keys = new Set(Array.from({ length: 50 }, () => blankLine().key))
    expect(keys.size).toBe(50)
  })
})

describe("what can be done with a document", () => {
  it("edits only drafts", () => { expect(canEditDraft("DRAFT")).toBe(true); expect(canEditDraft("SENT")).toBe(false); expect(canEditDraft("ISSUED")).toBe(false) })
  it("emails an invoice only once it is issued and not cancelled", () => {
    expect(canEmailInvoice("DRAFT")).toBe(false)
    expect(canEmailInvoice("CANCELLED")).toBe(false)
    for (const s of ["ISSUED", "PARTIALLY_PAID", "OVERDUE", "PAID"]) expect(canEmailInvoice(s)).toBe(true)
  })
  it("keeps a catalogue item's zero rate and uses the standard rate otherwise", () => {
    expect(vatForCatalogue(0)).toBe("zero")
    expect(vatForCatalogue(15)).toBe("standard")
    expect(vatForCatalogue(14)).toBe("standard")
  })
})
