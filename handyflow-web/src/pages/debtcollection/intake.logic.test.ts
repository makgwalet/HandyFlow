import { describe, it, expect } from "vitest"
import { filterProblem, daysLabel, coverNote, leftOutNotes, type IntakeRow } from "./intake.logic"

const row = (o: Partial<IntakeRow> = {}): IntakeRow => ({ customerId: "c", customerName: "Acme", overdueCount: 2, overdueOwed: 300, oldestDaysOverdue: 70, allOutstanding: 300, ...o })
const fmt = (n: number) => `R${n}`
describe("intake logic", () => {
  it("validates the filters", () => {
    expect(filterProblem("30", "")).toBeNull()
    expect(filterProblem("30", "100")).toBeNull()
    expect(filterProblem("0", "")).toMatch(/1 or more/)
    expect(filterProblem("1.5", "")).toMatch(/whole number/)
    expect(filterProblem("", "")).toMatch(/whole number/)
    expect(filterProblem("30", "-1")).toMatch(/negative/)
  })
  it("labels days", () => { expect(daysLabel(1)).toBe("1 day overdue"); expect(daysLabel(40)).toBe("40 days overdue") })
  it("says when the case will cover more than the overdue amount", () => {
    expect(coverNote(row(), fmt)).toBe("The case will cover R300.")
    expect(coverNote(row({ allOutstanding: 450 }), fmt)).toMatch(/everything this customer owes \(R450\)/)
  })
  it("explains what is left out", () => {
    expect(leftOutNotes({ walkInInvoices: 0, noDueDate: 0, truncated: false, totalCustomers: 3 }, 3)).toEqual([])
    const n = leftOutNotes({ walkInInvoices: 2, noDueDate: 1, truncated: true, totalCustomers: 250 }, 200)
    expect(n).toHaveLength(3)
    expect(n[0]).toMatch(/200 of 250/)
    expect(n[1]).toMatch(/2 outstanding invoices have no customer/)
    expect(n[2]).toMatch(/1 outstanding invoice has no due date/)
  })
})
