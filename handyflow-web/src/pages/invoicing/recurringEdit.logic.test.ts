import { describe, it, expect } from "vitest"
import { canEditLines, dateInput, detailsError, detailsFrom, lineChanged, lineError, lineFrom, toDetailsPayload, toLinePayload } from "./recurringEdit.logic"

const form = (o: any = {}) => ({ title: "Monthly fee", notes: "", endDate: "", walkinName: "", walkinEmail: "", walkinPhone: "", review: false, ...o })

describe("recurring edit", () => {
  it("shows the end date as the South African day", () => {
    expect(dateInput("2026-12-31T21:59:59Z")).toBe("2026-12-31")
    expect(dateInput("2026-12-31T22:30:00Z")).toBe("2027-01-01")
    expect(dateInput(null)).toBe("")
    expect(dateInput("junk")).toBe("")
  })
  it("fills the form from the schedule", () => {
    expect(detailsFrom({ title: "T", walkinClientName: null, notes: null, endDate: null })).toEqual(form({ title: "T" }))
  })
  it("checks the details before sending", () => {
    expect(detailsError(form({ title: " " }), true)).toMatch(/title/i)
    expect(detailsError(form({ endDate: "2026-01-01" }), true, "2026-01-01T00:00:00Z")).toMatch(/after the start/i)
    expect(detailsError(form({ endDate: "2026-06-01" }), true, "2026-01-01T00:00:00Z")).toBeNull()
    expect(detailsError(form(), false)).toMatch(/name/i)
    expect(detailsError(form({ walkinName: "Sam", walkinEmail: "nope" }), false)).toMatch(/email/i)
    expect(detailsError(form({ walkinName: "Sam", walkinEmail: "s@a.co" }), false)).toBeNull()
    expect(detailsError(form({ walkinEmail: "junk" }), true)).toBeNull()
  })
  it("sends the end of the chosen day and only sends walk-in details for a walk-in", () => {
    expect(toDetailsPayload(form({ endDate: "2026-12-31" }), true)).toEqual({ title: "Monthly fee", notes: undefined, endDate: "2026-12-31T21:59:59.000Z", reviewBeforeIssue: false })
    const w = toDetailsPayload(form({ walkinName: " Sam ", walkinEmail: "", walkinPhone: "082" }), false)
    expect(w).toMatchObject({ walkinClientName: "Sam", walkinClientEmail: undefined, walkinClientPhone: "082" })
  })
  it("carries the review option both ways", () => {
    expect(detailsFrom({ title: "T", walkinClientName: null, reviewBeforeIssue: true }).review).toBe(true)
    expect(detailsFrom({ title: "T", walkinClientName: null }).review).toBe(false)
    expect(toDetailsPayload(form({ review: true }), true).reviewBeforeIssue).toBe(true)
  })
  it("checks and sends a line", () => {
    const l = { description: "Security", unit: "month", quantity: 1, unitPrice: 4000, lineTotal: 4000 }
    expect(lineFrom(l)).toEqual({ description: "Security", unit: "month", quantity: "1", unitPrice: "4000" })
    expect(lineError({ description: "", unit: "m", quantity: "1", unitPrice: "1" })).toMatch(/description/i)
    expect(lineError({ description: "x", unit: " ", quantity: "1", unitPrice: "1" })).toMatch(/unit/i)
    expect(lineError({ description: "x", unit: "m", quantity: "0", unitPrice: "1" })).toMatch(/quantity/i)
    expect(lineError({ description: "x", unit: "m", quantity: "1", unitPrice: "" })).toMatch(/price/i)
    expect(lineError({ description: "x", unit: "m", quantity: "1", unitPrice: "0" })).toBeNull()
    expect(toLinePayload({ description: " x ", unit: "m", quantity: "2", unitPrice: "10.5" })).toEqual({ description: "x", unit: "m", quantity: 2, unitPrice: 10.5 })
    expect(lineChanged(lineFrom(l), l)).toBe(false)
    expect(lineChanged({ ...lineFrom(l), unitPrice: "4100" }, l)).toBe(true)
  })
  it("lets lines be edited only on a live schedule priced by lines", () => {
    expect(canEditLines({ status: "ACTIVE", variableHours: false })).toBe(true)
    expect(canEditLines({ status: "PAUSED", variableHours: false })).toBe(true)
    expect(canEditLines({ status: "CANCELLED", variableHours: false })).toBe(false)
    expect(canEditLines({ status: "ACTIVE", variableHours: true })).toBe(false)
  })
})

import { newSchedulePayload } from "./recurringEdit.logic"
describe("new schedule payload", () => {
  const base = { title: "Monthly fee", notes: "", frequency: "MONTHLY", customDays: "", startDate: "2026-12-01", endDate: "", review: false, clientType: "existing" as const, customerId: "c1", walkinName: "", walkinEmail: "", walkinPhone: "" }
  it("sends a customer schedule", () => {
    const p = newSchedulePayload(base)
    expect(p).toMatchObject({ title: "Monthly fee", frequency: "MONTHLY", customerId: "c1" })
    expect(p.reviewBeforeIssue).toBeUndefined()
    expect(p).not.toHaveProperty("walkinClientName")
  })
  it("asks for review only when it was chosen", () => { expect(newSchedulePayload({ ...base, review: true }).reviewBeforeIssue).toBe(true) })
  it("sends the interval only for a custom frequency", () => {
    expect(newSchedulePayload({ ...base, customDays: "10" }).customIntervalDays).toBeUndefined()
    expect(newSchedulePayload({ ...base, frequency: "CUSTOM", customDays: "10" }).customIntervalDays).toBe(10)
  })
  it("sends a walk-in client's details instead of a customer", () => {
    const p = newSchedulePayload({ ...base, clientType: "walkin", walkinName: "Sam", walkinEmail: "", walkinPhone: "082" })
    expect(p).toMatchObject({ walkinClientName: "Sam", walkinClientPhone: "082" })
    expect(p.walkinClientEmail).toBeUndefined()
    expect(p).not.toHaveProperty("customerId")
  })
})
