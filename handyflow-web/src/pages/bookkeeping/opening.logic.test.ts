import { describe, expect, it } from "vitest"
import { isReady, openingBody, parseAmount, parseTrialBalance, type Preview } from "./opening.logic"

describe("parseAmount", () => {
  it("reads South African and English number styles", () => {
    expect(parseAmount("1 234,50")).toBe(1234.5)
    expect(parseAmount("1,234.50")).toBe(1234.5)
    expect(parseAmount("R1234.5")).toBe(1234.5)
    expect(parseAmount("1.234.567")).toBe(1234567)
    expect(parseAmount("1,234")).toBe(1234)
    expect(parseAmount("250,5")).toBe(250.5)
  })
  it("reads negatives and blanks", () => {
    expect(parseAmount("(250.00)")).toBe(-250)
    expect(parseAmount("-250")).toBe(-250)
    expect(parseAmount("250.00-")).toBe(-250)
    expect(parseAmount("")).toBe(0)
  })
  it("refuses what it cannot read with confidence", () => {
    expect(parseAmount("abc")).toBeNull()
    expect(parseAmount("1.234")).toBeNull() // could be 1,234 or 1.234: not guessed
    expect(parseAmount("12.345")).toBeNull()
  })
})

describe("parseTrialBalance", () => {
  it("reads code, debit and credit with a heading, in any delimiter", () => {
    const p = parseTrialBalance("Code;Name;Debit;Credit\n1000;Bank;500,00;\n2000;Creditors;;500,00")
    expect(p.problems).toEqual([])
    expect(p.rows).toEqual([{ code: "1000", debit: 500, credit: 0 }, { code: "2000", debit: 0, credit: 500 }])
  })
  it("reads three columns without a heading as code, debit, credit", () => {
    const p = parseTrialBalance("1000\t100\t0\n3000\t0\t100")
    expect(p.rows.length).toBe(2)
    expect(p.rows[1]).toEqual({ code: "3000", debit: 0, credit: 100 })
  })
  it("reads a single signed balance column: positive debit, negative credit", () => {
    const p = parseTrialBalance("Account,Balance\n1000,300\n2000,-300")
    expect(p.rows).toEqual([{ code: "1000", debit: 300, credit: 0 }, { code: "2000", debit: 0, credit: 300 }])
  })
  it("keeps quoted amounts with a comma together", () => {
    const p = parseTrialBalance('Code,Debit,Credit\n1000,"1,200.00",\n2000,,"1,200.00"')
    expect(p.rows.map(r => r.debit + r.credit)).toEqual([1200, 1200])
  })
  it("names the line it cannot read and does not guess", () => {
    const p = parseTrialBalance("1000,abc,0\n2000,5,0")
    expect(p.problems[0]).toContain("Line 1")
    expect(p.rows.length).toBe(1)
  })
  it("asks for input when empty", () => { expect(parseTrialBalance("  \n").problems[0]).toContain("Paste or upload") })
})

describe("isReady and the request", () => {
  const ok: Preview = { alreadyExists: false, result: { lines: [{ code: "1000", debit: 5, credit: 0 }], totalDebit: 5, totalCredit: 5, difference: 0, zeroRowsSkipped: 0, problems: [] } }
  it("is ready only when clean, balanced and no opening journal exists", () => {
    expect(isReady(ok)).toBe(true)
    expect(isReady({ ...ok, alreadyExists: true })).toBe(false)
    expect(isReady({ ...ok, result: { ...ok.result, difference: 10 } })).toBe(false)
    expect(isReady({ ...ok, result: { ...ok.result, problems: ["x"] } })).toBe(false)
    expect(isReady(null)).toBe(false)
  })
  it("sends a blank description as null", () => { expect(openingBody("2026-03-01", " ", []).description).toBeNull() })
})
