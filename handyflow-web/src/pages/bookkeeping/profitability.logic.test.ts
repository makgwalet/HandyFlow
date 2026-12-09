import { describe, expect, it } from "vitest"
import { defaultRange, leaking, percent, rangeProblem, type ProfitRow } from "./profitability.logic"

const row = (o: Partial<ProfitRow>): ProfitRow => ({ clientId: "c", clientName: "A", hours: 0, billableHours: 0, timeValue: 0, billedValue: 0, unbilledValue: 0, writtenOffValue: 0, invoiced: 0, realisationPct: null, revenuePerHour: null, ...o })

describe("profitability", () => {
  it("defaults to the 90 days to today", () => { expect(defaultRange(new Date(2026, 11, 9))).toEqual({ from: "2026-09-10", to: "2026-12-09" }) })
  it("checks the range", () => {
    expect(rangeProblem("2026-09-10", "2026-12-09")).toBeNull()
    expect(rangeProblem("", "2026-12-09")).not.toBeNull()
    expect(rangeProblem("2026-12-09", "2026-12-01")).not.toBeNull()
    expect(rangeProblem("2020-01-01", "2026-12-09")).not.toBeNull()
  })
  it("formats a percent", () => { expect(percent(80)).toBe("80.0%"); expect(percent(null)).toBe("—") })
  it("flags clients leaking over a fifth of their time value", () => {
    const rows = [row({ clientName: "A", timeValue: 1000, unbilledValue: 100 }), row({ clientName: "B", timeValue: 1000, unbilledValue: 150, writtenOffValue: 200 }), row({ clientName: "C", timeValue: 1000, writtenOffValue: 500 }), row({ clientName: "D" })]
    expect(leaking(rows).map(r => r.clientName)).toEqual(["C", "B"])
  })
})
