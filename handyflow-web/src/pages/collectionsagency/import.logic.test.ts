import { describe, it, expect } from "vitest"
import { splitCsv, parseAmount, parseDate, parseImport, statedProblem, toStated } from "./import.logic"

describe("import logic", () => {
  it("splits commas, semicolons and tabs, and quoted cells", () => {
    expect(splitCsv('a,b\n"x, y",z')).toEqual([["a", "b"], ["x, y", "z"]])
    expect(splitCsv("a;b\r\n1;2")).toEqual([["a", "b"], ["1", "2"]])
    expect(splitCsv("a\tb\n1\t2")).toEqual([["a", "b"], ["1", "2"]])
    expect(splitCsv('a,b\n"say ""hi""",z')[1][0]).toBe('say "hi"')
    expect(splitCsv("a,b\n\n1,2\n")).toEqual([["a", "b"], ["1", "2"]])
  })
  it("reads South African and English amounts", () => {
    expect(parseAmount("1234.50")).toBe(1234.5)
    expect(parseAmount("R 1 234,50")).toBe(1234.5)
    expect(parseAmount("R1,234.50")).toBe(1234.5)
    expect(parseAmount("1.234,50")).toBe(1234.5)
    expect(parseAmount("1,234")).toBe(1234)
    expect(parseAmount("abc")).toBeNull()
    expect(parseAmount("")).toBeNull()
  })
  it("reads dates and rejects impossible ones", () => {
    expect(parseDate("2026-03-05")).toBe("2026-03-05")
    expect(parseDate("05/03/2026")).toBe("2026-03-05")
    expect(parseDate("31/02/2026")).toBeNull()
    expect(parseDate("March 5")).toBeNull()
    expect(parseDate("")).toBeNull()
  })
  it("maps columns by their usual names and reports the rest", () => {
    const r = parseImport("Account Number,Debtor Name,Balance,Cell,Branch\nA1,Ann Smith,R1 500.00,0821234567,Durban\nA2,Bob,200,,Cape Town")
    expect(r.missingRequired).toEqual([])
    expect(r.unknownColumns).toEqual(["Branch"])
    expect(r.lines).toHaveLength(2)
    expect(r.lines[0]).toMatchObject({ accountReference: "A1", debtorName: "Ann Smith", originalDebtAmount: 1500, debtorPhone: "0821234567" })
  })
  it("says which required columns are missing", () => {
    expect(parseImport("Reference,Phone\nA1,082").missingRequired).toEqual(["debtor name", "amount"])
    expect(parseImport("").missingRequired).toEqual(["debtor name", "amount"])
  })
  it("notes cells it could not read, by row", () => {
    const r = parseImport("Name,Amount,Date\nAnn,12x,2026-01-01\nBob,10,99/99/2026")
    expect(r.rowNotes).toEqual([{ row: 1, message: '"12x" is not an amount.' }, { row: 2, message: expect.stringContaining("not a date") }])
    expect(r.lines[0].originalDebtAmount).toBeNull()
  })
  it("checks the stated count and total", () => {
    expect(statedProblem("", "")).toBeNull()
    expect(statedProblem("2.5", "")).toMatch(/whole number/)
    expect(statedProblem("", "abc")).toMatch(/amount/)
    expect(toStated(" 3", "R1 000,50")).toEqual({ statedCount: 3, statedTotal: 1000.5 })
    expect(toStated("", "")).toEqual({ statedCount: null, statedTotal: null })
  })
})
