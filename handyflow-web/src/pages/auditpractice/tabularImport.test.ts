import { describe, it, expect } from "vitest"
import { parseDelimited, parseAmount, parseDate, guessMapping, convert } from "./tabularImport"

describe("parseDelimited", () => {
  it("reads quoted commas and doubled quotes, and picks the delimiter", () => {
    const { rows, delimiter } = parseDelimited('Code,Name,Debit\n1000,"Bank, main",100.00\n2000,"The ""big"" one",\n')
    expect(delimiter).toBe(",")
    expect(rows).toEqual([["Code", "Name", "Debit"], ["1000", "Bank, main", "100.00"], ["2000", 'The "big" one', ""]])
    expect(parseDelimited("a;b;c\n1;2,5;3").delimiter).toBe(";")
    expect(parseDelimited("a\tb\n1\t2").delimiter).toBe("\t")
    expect(parseDelimited("﻿a,b\r\n1,2\r\n").rows).toEqual([["a", "b"], ["1", "2"]])
  })
})

describe("parseAmount", () => {
  it("reads the ways exports write numbers", () => {
    expect(parseAmount("")).toBe(0)
    expect(parseAmount("1234.50")).toBe(1234.5)
    expect(parseAmount("1,234.50")).toBe(1234.5)
    expect(parseAmount("1.234,50")).toBe(1234.5)
    expect(parseAmount("1234,50")).toBe(1234.5)
    expect(parseAmount("1,234")).toBe(1234)
    expect(parseAmount("R 1 234.50")).toBe(1234.5)
    expect(parseAmount("(500.00)")).toBe(-500)
    expect(parseAmount("500.00-")).toBe(-500)
    expect(parseAmount("-500")).toBe(-500)
    expect(parseAmount("abc")).toBeNull()
    expect(parseAmount("1.2.3")).toBeNull()
  })
})

describe("parseDate", () => {
  it("reads ISO and day or month first, and refuses impossible dates", () => {
    expect(parseDate("2026-02-28", "DMY")).toBe("2026-02-28")
    expect(parseDate("28/02/2026", "DMY")).toBe("2026-02-28")
    expect(parseDate("02/28/2026", "MDY")).toBe("2026-02-28")
    expect(parseDate("03/04/2026", "DMY")).toBe("2026-04-03")
    expect(parseDate("03/04/2026", "MDY")).toBe("2026-03-04")
    expect(parseDate("31/02/2026", "DMY")).toBeNull()
    expect(parseDate("soon", "DMY")).toBeNull()
  })
})

describe("guessMapping and convert (trial balance)", () => {
  const rows = [["Account Code", "Account Name", "Debit", "Credit"], ["1000", "Bank, main", "15 000.00", ""], ["2000", "Creditors", "", "15,000.00"]]
  it("maps by heading and writes tab-separated lines", () => {
    const m = guessMapping("TB", rows[0])
    expect(m).toMatchObject({ code: 0, name: 1, debit: 2, credit: 3, balance: -1 })
    const c = convert("TB", rows, true, m, "DMY")
    expect(c.problems).toEqual([])
    expect(c.text).toBe("1000\tBank, main\t15000.00\t\n2000\tCreditors\t\t15000.00")
    expect(c.lines).toBe(2)
  })
  it("splits one signed balance column into debit and credit", () => {
    const r = [["Code", "Name", "Balance"], ["1000", "Bank", "100"], ["2000", "Creditors", "(100)"]]
    const m = guessMapping("TB", r[0])
    expect(m.balance).toBe(2)
    expect(convert("TB", r, true, m, "DMY").text).toBe("1000\tBank\t100.00\t\n2000\tCreditors\t\t100.00")
  })
  it("says what is missing or wrong, with the line number in the file", () => {
    const m = guessMapping("TB", ["x", "y"])
    expect(convert("TB", [["x", "y"]], true, m, "DMY").problems.join(" ")).toMatch(/Account code/)
    const r = [["Code", "Name", "Debit", "Credit"], ["1000", "Bank", "x1", ""]]
    expect(convert("TB", r, true, guessMapping("TB", r[0]), "DMY").problems).toEqual(["Line 2: an amount is not a number."])
  })
})

describe("convert (journals)", () => {
  it("reads dates in the chosen order and carries who posted", () => {
    const r = [["Journal No", "Posting Date", "Account", "Narration", "Debit", "Credit", "User"], ["J1", "28/02/2026", "1000", "Sale", "100", "", "amy"], ["J1", "28/02/2026", "4000", "Sale", "", "100", "amy"]]
    const m = guessMapping("JOURNAL", r[0])
    expect(m).toMatchObject({ entry: 0, date: 1, account: 2, description: 3, debit: 4, credit: 5, postedBy: 6 })
    const c = convert("JOURNAL", r, true, m, "DMY")
    expect(c.problems).toEqual([])
    expect(c.text.split("\n")[0]).toBe("J1\t2026-02-28\t1000\tSale\t100.00\t\tamy")
    expect(convert("JOURNAL", [["J1", "31/02/2026", "1000", "x", "1", "", ""]], false, { entry: 0, date: 1, account: 2, description: 3, debit: 4, credit: 5, postedBy: 6 }, "DMY").problems[0]).toMatch(/date could not be read/)
  })
})
