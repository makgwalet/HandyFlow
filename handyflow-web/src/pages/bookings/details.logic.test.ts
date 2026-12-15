import { describe, expect, it } from "vitest"
import { canEditDetails, changed, checkDetails, toForm } from "./details.logic"

const ok = { clientName: "Thandi", clientEmail: "", clientPhone: "", notes: "" }

describe("details", () => {
  it("edits only bookings in play", () => {
    for (const s of ["PENDING", "CONFIRMED", "IN_PROGRESS"]) expect(canEditDetails(s)).toBe(true)
    for (const s of ["COMPLETED", "CANCELLED", "NO_SHOW"]) expect(canEditDetails(s)).toBe(false)
  })
  it("accepts a plain form", () => { expect(checkDetails(ok)).toBeNull() })
  it("needs a name", () => { expect(checkDetails({ ...ok, clientName: "  " })).toMatch(/name/) })
  it("checks email only when typed", () => {
    expect(checkDetails({ ...ok, clientEmail: "a@b.co.za" })).toBeNull()
    expect(checkDetails({ ...ok, clientEmail: "a@b" })).toMatch(/email/)
  })
  it("limits notes", () => { expect(checkDetails({ ...ok, notes: "x".repeat(2001) })).toMatch(/notes/) })
  it("spots a change but ignores outer spaces", () => {
    expect(changed(ok, { ...ok, clientName: " Thandi " })).toBe(false)
    expect(changed(ok, { ...ok, notes: "gate code 1234" })).toBe(true)
  })
  it("fills from a booking with missing parts", () => { expect(toForm({ clientName: "A", notes: null })).toEqual({ clientName: "A", clientEmail: "", clientPhone: "", notes: "" }) })
})
