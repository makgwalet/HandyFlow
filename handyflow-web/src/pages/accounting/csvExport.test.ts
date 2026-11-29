import { describe, expect, it } from "vitest"
import { csvCell, fileName, toCsv } from "./csvExport"

describe("csvCell", () => {
  it("leaves plain text and numbers alone", () => {
    expect(csvCell("Bank")).toBe("Bank")
    expect(csvCell(1234.5)).toBe("1234.5")
    expect(csvCell(-10)).toBe("-10")
  })
  it("quotes commas, quotes and line breaks", () => {
    expect(csvCell("Smith, J")).toBe('"Smith, J"')
    expect(csvCell('5" pipe')).toBe('"5"" pipe"')
    expect(csvCell("a\nb")).toBe('"a\nb"')
  })
  it("defuses text that Excel would run as a formula, but not numbers", () => {
    expect(csvCell("=HYPERLINK(\"x\")")).toBe('"\'=HYPERLINK(""x"")"')
    expect(csvCell("+27 82")).toBe("'+27 82")
    expect(csvCell("-cmd")).toBe("'-cmd")
    expect(csvCell("@sum")).toBe("'@sum")
    expect(csvCell(-5)).toBe("-5")
  })
  it("writes nothing for empty and non-finite values", () => {
    expect(csvCell(null)).toBe("")
    expect(csvCell(undefined)).toBe("")
    expect(csvCell(Number.NaN)).toBe("")
  })
})

describe("toCsv and fileName", () => {
  it("joins rows with CRLF and starts with a byte-order mark", () => {
    expect(toCsv([["a", "b"], [1, null]])).toBe("﻿a,b\r\n1,\r\n")
  })
  it("makes a safe file name", () => {
    expect(fileName("Balance sheet 2026/03/31")).toBe("Balance-sheet-2026-03-31.csv")
    expect(fileName("///")).toBe("export.csv")
  })
})
