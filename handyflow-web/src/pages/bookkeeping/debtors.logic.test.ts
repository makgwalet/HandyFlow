import { describe, expect, it } from "vitest"
import { lateShare, toChase, type DebtorRow } from "./debtors.logic"

const row = (o: Partial<DebtorRow>): DebtorRow => ({ clientId: "c", clientName: "A", current: 0, d1to30: 0, d31to60: 0, d61to90: 0, d90plus: 0, total: 0, oldestDaysLate: 0, invoices: 0, ...o })

describe("aged debtors", () => {
  it("late share counts only what is over 30 days", () => {
    expect(lateShare(row({ current: 100, d1to30: 100, d31to60: 100, d90plus: 100, total: 400 }))).toBe(50)
    expect(lateShare(row({}))).toBe(0)
  })
  it("chase list is over-60-day clients, oldest first", () => {
    const rows = [row({ clientName: "A", d1to30: 50, total: 50, oldestDaysLate: 20 }), row({ clientName: "B", d61to90: 10, total: 10, oldestDaysLate: 70 }), row({ clientName: "C", d90plus: 5, total: 5, oldestDaysLate: 120 })]
    expect(toChase(rows).map(r => r.clientName)).toEqual(["C", "B"])
  })
})
