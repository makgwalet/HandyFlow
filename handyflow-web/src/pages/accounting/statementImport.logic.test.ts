import { describe, expect, it } from "vitest"
import { detectColumns, mappingProblem, parseCsv, parseMoney, prepare, toBase64, toStandardCsv } from "./statementImport.logic"

describe("parseCsv", () => {
  it("reads quotes, doubled quotes and a BOM", () => {
    expect(parseCsv('﻿Date,Description\n2026-01-02,"Smith, J ""Ltd"""\n')).toEqual([["Date", "Description"], ["2026-01-02", 'Smith, J "Ltd"']])
  })
  it("detects semicolons and tabs", () => {
    expect(parseCsv("a;b;c\n1;2;3")[1]).toEqual(["1", "2", "3"])
    expect(parseCsv("a\tb\n1\t2")[1]).toEqual(["1", "2"])
  })
  it("skips blank lines and handles CRLF", () => {
    expect(parseCsv("a,b\r\n\r\n1,2\r\n")).toEqual([["a", "b"], ["1", "2"]])
  })
})

describe("detectColumns", () => {
  it("finds the usual headers regardless of order and case", () => {
    const m = detectColumns(["Posting Date", "DETAILS", "Debit", "Credit", "Balance"])
    expect(m).toMatchObject({ date: 0, description: 1, debit: 2, credit: 3, balance: 4, amount: -1, reference: -1 })
  })
  it("uses a signed amount column when there is no debit and credit pair", () => {
    expect(detectColumns(["Date", "Description", "Reference", "Amount"])).toMatchObject({ amount: 3, reference: 2, debit: -1 })
  })
  it("leaves unknown headers unmapped", () => {
    expect(detectColumns(["When", "What", "How much"]).date).toBe(-1)
  })
})

describe("mappingProblem", () => {
  it("needs a date, a description and an amount (or debit and credit)", () => {
    expect(mappingProblem({ date: -1, description: 1, reference: -1, amount: 2, debit: -1, credit: -1, balance: -1 })).toContain("Date")
    expect(mappingProblem({ date: 0, description: -1, reference: -1, amount: 2, debit: -1, credit: -1, balance: -1 })).toContain("Description")
    expect(mappingProblem({ date: 0, description: 1, reference: -1, amount: -1, debit: 2, credit: -1, balance: -1 })).toContain("Amount")
    expect(mappingProblem({ date: 0, description: 1, reference: -1, amount: -1, debit: 2, credit: 3, balance: -1 })).toBeNull()
  })
  it("refuses one column used twice", () => {
    expect(mappingProblem({ date: 0, description: 0, reference: -1, amount: 2, debit: -1, credit: -1, balance: -1 })).toContain("same column")
  })
})

describe("parseMoney", () => {
  it("reads the ways banks write amounts", () => {
    expect(parseMoney("R 1 234,50")).toBe("1234.50")
    expect(parseMoney("1,234.50")).toBe("1234.50")
    expect(parseMoney("1.234,50")).toBe("1234.50")
    expect(parseMoney("(50.00)")).toBe("-50.00")
    expect(parseMoney("50.00-")).toBe("-50.00")
    expect(parseMoney("-50")).toBe("-50")
    expect(parseMoney("0,00")).toBe("0.00")
  })
  it("tells blank from not a number", () => {
    expect(parseMoney("  ")).toBeNull()
    expect(parseMoney("abc")).toBeUndefined()
    expect(parseMoney("12.3.4")).toBeUndefined()
    expect(parseMoney("1,234")).toBeUndefined()
    expect(parseMoney("1,234.00")).toBe("1234.00")
  })
})

describe("prepare", () => {
  const table = [
    ["Date", "Details", "Debit", "Credit", "Balance"],
    ["2026-01-02", "Rent", "5 000,00", "", "10 000,00"],
    ["2026-01-03", "Customer EFT", "", "1 500,00", "11 500,00"],
    ["2026-01-04", "Bad", "abc", "", ""],
    ["", "No date", "1", "", ""],
    ["2026-01-05", "Both", "1", "2", ""],
    ["2026-01-06", "Nothing", "", "", ""],
  ]
  it("turns debit and credit columns into one signed amount", () => {
    const m = detectColumns(table[0])
    const p = prepare(table, m)
    expect(p.rows).toEqual([["2026-01-02", "Rent", "", "-5000.00", "10000.00"], ["2026-01-03", "Customer EFT", "", "1500.00", "11500.00"]])
    expect(p.hasBalance).toBe(true)
  })
  it("lists the rows it leaves out and why, never guessing", () => {
    const p = prepare(table, detectColumns(table[0]))
    expect(p.problems).toEqual(["Row 4: the amount is not a number", "Row 5: no date", "Row 6: both money in and money out are filled in", "Row 7: no amount"])
  })
  it("keeps a signed amount as it is", () => {
    const t = [["Date", "Description", "Reference", "Amount"], ["2026-01-02", "x", "r1", "-12.50"]]
    expect(prepare(t, detectColumns(t[0])).rows).toEqual([["2026-01-02", "x", "r1", "-12.50"]])
  })
  it("writes the standard header and quotes cells that need it", () => {
    const t = [["Date", "Description", "Amount"], ["2026-01-02", 'A, "B"', "5"]]
    const csv = toStandardCsv(prepare(t, detectColumns(t[0])))
    expect(csv).toBe('Date,Description,Reference,Amount\r\n2026-01-02,"A, ""B""",,5\r\n')
  })
  it("encodes accents as UTF-8 base64", () => {
    expect(toBase64("é")).toBe("w6k=")
  })
})
