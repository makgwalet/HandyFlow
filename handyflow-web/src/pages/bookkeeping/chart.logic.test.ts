import { describe, expect, it } from "vitest"
import { addedMessage, chartReady, parseChartImport } from "./chart.logic"

describe("parseChartImport", () => {
  it("finds the columns by heading, in any order", () => {
    const p = parseChartImport("Account Name,Account Code,Category\nSales,4000,Income\nRent,6200,Expenses")
    expect(p.problems).toEqual([])
    expect(p.rows).toEqual([{ code: "4000", name: "Sales", type: "Income", subtype: null }, { code: "6200", name: "Rent", type: "Expenses", subtype: null }])
  })
  it("reads code, name, type without a heading", () => {
    const p = parseChartImport("1000\tBank\tAsset\n2000\tCreditors\tLiability\tCurrent Liability")
    expect(p.rows.length).toBe(2)
    expect(p.rows[1].subtype).toBe("Current Liability")
  })
  it("separates a subtype column from the type column", () => {
    const p = parseChartImport("Code;Name;Type;Subtype\n1000;Bank;Asset;Current Asset")
    expect(p.rows[0]).toEqual({ code: "1000", name: "Bank", type: "Asset", subtype: "Current Asset" })
  })
  it("names a line missing its code or name", () => {
    const p = parseChartImport("1000,Bank,Asset\n,No code,Asset")
    expect(p.problems[0]).toContain("Line 2")
    expect(p.rows.length).toBe(1)
  })
  it("asks for input when empty", () => { expect(parseChartImport("\n ").problems[0]).toContain("Paste or upload") })
})

describe("chartReady and the message", () => {
  const c = { toAdd: [{ code: "7000", name: "X", type: "EXPENSE", subtype: "OPERATING_EXPENSE" }], alreadyThere: [], problems: [] }
  it("is ready only with something to add and nothing wrong", () => {
    expect(chartReady(c)).toBe(true)
    expect(chartReady({ ...c, toAdd: [] })).toBe(false)
    expect(chartReady({ ...c, problems: ["x"] })).toBe(false)
    expect(chartReady(null)).toBe(false)
  })
  it("says what was added and what was left", () => {
    expect(addedMessage(1, 0)).toBe("Added 1 account.")
    expect(addedMessage(3, 2)).toContain("2 were already on the chart and left as they are")
  })
})
