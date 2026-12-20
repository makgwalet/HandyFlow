import { describe, it, expect } from "vitest"
import { supplierEditProblem, supplierEditBody, codingProblem, locationProblem, ratingLabel, pct, type SupplierEditForm } from "./scmEdit"

const f = (o: Partial<SupplierEditForm> = {}): SupplierEditForm => ({ name: "Acme", contactName: "", contactEmail: "", contactPhone: "", bbbeeLevel: "", bbbeeExpiry: "", paymentTermsDays: "30", notes: "", ...o })

describe("supplier edit", () => {
  it("accepts a good form", () => { expect(supplierEditProblem(f({ contactEmail: "a@b.co.za", bbbeeLevel: "4" }))).toBeNull() })
  it("refuses bad values", () => {
    expect(supplierEditProblem(f({ name: " " }))).toMatch(/name/)
    expect(supplierEditProblem(f({ contactEmail: "nope" }))).toMatch(/email/)
    expect(supplierEditProblem(f({ bbbeeLevel: "9" }))).toMatch(/1 to 8/)
    expect(supplierEditProblem(f({ paymentTermsDays: "-1" }))).toMatch(/0 to 365/)
    expect(supplierEditProblem(f({ paymentTermsDays: "30.5" }))).toMatch(/0 to 365/)
  })
  it("sends only what was filled in and never the status", () => {
    const b = supplierEditBody(f({ bbbeeLevel: "2" })) as Record<string, unknown>
    expect(b.name).toBe("Acme"); expect(b.bbbeeLevel).toBe(2); expect(b.paymentTermsDays).toBe(30)
    expect(b.contactName).toBeUndefined(); expect("status" in b).toBe(false)
  })
})

describe("invoice coding and locations", () => {
  it("needs at least one code", () => {
    expect(codingProblem("", " ", "")).toMatch(/Fill in/)
    expect(codingProblem("Ops", "", "")).toBeNull()
    expect(codingProblem("x".repeat(101), "", "")).toMatch(/100/)
  })
  it("checks a location", () => {
    expect(locationProblem("", "SITE")).toMatch(/name/)
    expect(locationProblem("Truck 3", "BOAT")).toMatch(/type/)
    expect(locationProblem("Truck 3", "VEHICLE")).toBeNull()
  })
  it("words the scorecard", () => {
    expect(ratingLabel("B")).toBe("B: good"); expect(ratingLabel(null)).toBe("Not enough data yet")
    expect(pct(87.6)).toBe("88%"); expect(pct(null)).toBe("—")
  })
})
