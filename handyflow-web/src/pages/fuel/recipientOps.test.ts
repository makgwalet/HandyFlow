import { describe, expect, it } from "vitest"
import { availableKinds, customerChoice, machineChoice, recipientFields, dispatchUnitCost, recipientKey, recipientReady, vehicleChoice } from "./recipientOps"

const truck = vehicleChoice({ id: "v1", registration: "CA 123-456", make: "Isuzu", model: "FTR" })
const dozer = machineChoice({ id: "a1", name: "D9 Dozer", fleetNumber: "EM-01" })

describe("dispatch recipient (audit E5)", () => {
  it("offers Fleet and Machine only when the company has those modules", () => {
    expect(availableKinds(false, false)).toEqual(["CUSTOMER", "OTHER"])
    expect(availableKinds(true, true)).toEqual(["VEHICLE", "MACHINE", "CUSTOMER", "OTHER"])
  })

  it("labels what the operator will recognise", () => {
    expect(truck.label).toBe("CA 123-456 — Isuzu FTR")
    expect(dozer.label).toBe("EM-01 · D9 Dozer")
    expect(vehicleChoice({ id: "x" }).label).toBe("Vehicle")
    expect(customerChoice({ crmCustomerId: "c1", customerName: "Boer Transport" })).toEqual({ id: "c1", label: "Boer Transport" })
    expect(customerChoice({ crmCustomerId: null, customerName: "No CRM link" })).toBeNull()
  })

  it("a picked vehicle sets only the vehicle id, and names the recipient from the list", () => {
    expect(recipientFields({ kind: "VEHICLE", id: "v1", text: "" }, [truck]))
      .toEqual({ vehicleId: "v1", assetId: null, customerId: null, recipientName: "CA 123-456 — Isuzu FTR" })
  })

  it("a machine and a customer set their own id", () => {
    expect(recipientFields({ kind: "MACHINE", id: "a1", text: "" }, [dozer]).assetId).toBe("a1")
    expect(recipientFields({ kind: "CUSTOMER", id: "c1", text: "" }, [{ id: "c1", label: "Boer Transport" }]).customerId).toBe("c1")
  })

  it("someone else is free text and sets no id", () => {
    expect(recipientFields({ kind: "OTHER", id: "v1", text: "  Contractor bakkie " }, [truck]))
      .toEqual({ vehicleId: null, assetId: null, customerId: null, recipientName: "Contractor bakkie" })
  })

  it("is not ready until something is chosen or typed, and a stale id from another list does not count", () => {
    expect(recipientReady({ kind: "VEHICLE", id: "", text: "" }, [truck])).toBe(false)
    expect(recipientReady({ kind: "VEHICLE", id: "gone", text: "" }, [truck])).toBe(false)
    expect(recipientReady({ kind: "OTHER", id: "", text: "   " }, [])).toBe(false)
    expect(recipientReady({ kind: "VEHICLE", id: "v1", text: "" }, [truck])).toBe(true)
    expect(recipientReady({ kind: "OTHER", id: "", text: "Farm bakkie" }, [])).toBe(true)
  })

  it("groups by id so 'Truck 1' and 'truck  1' are one line, and different ids stay apart", () => {
    expect(recipientKey({ vehicleId: "v1", recipientName: "Truck 1" })).toBe(recipientKey({ vehicleId: "v1", recipientName: "truck 1" }))
    expect(recipientKey({ vehicleId: "v1" })).not.toBe(recipientKey({ vehicleId: "v2" }))
    expect(recipientKey({ recipientName: "Truck 1" })).toBe(recipientKey({ recipientName: "truck   1 " }))
    expect(recipientKey({})).toBe("none")
  })
})

describe("dispatch unit cost (usage view)", () => {
  it("prefers the tank cost at the time over the selling price", () => {
    expect(dispatchUnitCost({ costPerLitreAtSale: 20.5, pricePerLitre: 25 })).toBe(20.5)
    expect(dispatchUnitCost({ costPerLitreAtSale: "20.5", pricePerLitre: "25" })).toBe(20.5)
  })
  it("falls back to the selling price, and to nothing", () => {
    expect(dispatchUnitCost({ costPerLitreAtSale: null, pricePerLitre: 25 })).toBe(25)
    expect(dispatchUnitCost({ pricePerLitre: "25" })).toBe(25)
    expect(dispatchUnitCost({ costPerLitreAtSale: null, pricePerLitre: null })).toBeNull()
    expect(dispatchUnitCost({ costPerLitreAtSale: "", pricePerLitre: "abc" })).toBeNull()
  })
  it("a recorded cost of zero is a cost, not a missing one", () => {
    expect(dispatchUnitCost({ costPerLitreAtSale: 0, pricePerLitre: 25 })).toBe(0)
  })
})
