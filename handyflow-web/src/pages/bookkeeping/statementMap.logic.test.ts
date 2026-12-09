import { describe, expect, it } from "vitest"
import { analyse, detectDateFormat, mapRows, parseDateAs, toStandardCsv, utf8ToBase64 } from "./statementMap.logic"

describe("dates", () => {
  it("reads the usual styles and refuses impossible dates", () => {
    expect(parseDateAs("2026-03-01", "DMY")).toBe("2026-03-01")
    expect(parseDateAs("20260301", "DMY")).toBe("2026-03-01")
    expect(parseDateAs("01/03/2026", "DMY")).toBe("2026-03-01")
    expect(parseDateAs("03/01/2026", "MDY")).toBe("2026-03-01")
    expect(parseDateAs("1 Mar 2026", "DMY")).toBe("2026-03-01")
    expect(parseDateAs("2026/03/01 00:00:00", "DMY")).toBe("2026-03-01")
    expect(parseDateAs("31/02/2026", "DMY")).toBeNull()
    expect(parseDateAs("", "DMY")).toBeNull()
  })
  it("decides the style from the samples, and says when it cannot", () => {
    expect(detectDateFormat(["25/03/2026", "01/04/2026"])).toEqual({ format: "DMY", ambiguous: false })
    expect(detectDateFormat(["03/25/2026"])).toEqual({ format: "MDY", ambiguous: false })
    expect(detectDateFormat(["03/04/2026"])).toEqual({ format: "DMY", ambiguous: true })
    expect(detectDateFormat(["2026-03-04"])).toEqual({ format: "YMD", ambiguous: false })
  })
})

describe("analyse", () => {
  it("skips details above the heading and finds columns by name", () => {
    const a = analyse("Account: 6200123\nStatement period: March\nDate,Description,Reference,Amount,Balance\n01/03/2026,ENGEN,R1,-250.00,750.00\n02/03/2026,SALE,,900.00,1650.00")
    expect(a.headers[0]).toBe("Date")
    expect(a.rows.length).toBe(2)
    expect(a.guess).toMatchObject({ date: 0, description: 1, reference: 2, amount: 3, debit: -1, credit: -1 })
    expect(a.rows[0].line).toBe(4)
  })
  it("finds separate debit and credit columns", () => {
    const a = analyse("Date;Narrative;Debit;Credit\n01/03/2026;ENGEN;250,00;\n02/03/2026;SALE;;900,00")
    expect(a.guess).toMatchObject({ date: 0, description: 1, debit: 2, credit: 3, amount: -1 })
  })
  it("guesses without a heading and says so", () => {
    const a = analyse("2026-03-01,ENGEN,-250.00\n2026-03-02,SALE,900.00")
    expect(a.guess).toMatchObject({ date: 0, description: 1, amount: 2 })
    expect(a.warnings[0]).toContain("No heading row")
  })
  it("warns about ambiguous dates", () => {
    expect(analyse("Date,Description,Amount\n03/04/2026,X,1").warnings.join(" ")).toContain("could be 3 April or 4 March")
  })
})

describe("mapRows", () => {
  it("maps an amount column", () => {
    const a = analyse("Date,Description,Reference,Amount\n01/03/2026,ENGEN,R1,\"-1 250,50\"\n02/03/2026,SALE,,900")
    const m = mapRows(a, a.guess)
    expect(m.problems).toEqual([])
    expect(m.lines.map(l => l.amount)).toEqual([-1250.5, 900])
    expect(m.lines[0].date).toBe("2026-03-01")
  })
  it("takes credit less debit from separate columns", () => {
    const a = analyse("Date,Description,Debit,Credit\n01/03/2026,ENGEN,250.00,\n02/03/2026,SALE,,900.00")
    expect(mapRows(a, a.guess).lines.map(l => l.amount)).toEqual([-250, 900])
  })
  it("skips balance lines with no date and names other unreadable lines", () => {
    const a = analyse("Date,Description,Amount\n01/03/2026,ENGEN,-5\n,Closing balance,100\n02/13/2026x,BAD,5\n03/03/2026,NOAMT,abc")
    const m = mapRows(a, a.guess)
    expect(m.skippedSummaryRows).toBe(1)
    expect(m.problems.some(p => p.startsWith("Line 4"))).toBe(true)
    expect(m.problems.some(p => p.startsWith("Line 5"))).toBe(true)
  })
  it("will not guess a missing column", () => {
    const a = analyse("Date,Description,Amount\n01/03/2026,X,1")
    expect(mapRows(a, { ...a.guess, amount: -1 }).problems[0]).toContain("amount column")
  })
})

describe("output", () => {
  it("writes the standard file with quoted text and two decimals", () => {
    const csv = toStandardCsv([{ line: 2, date: "2026-03-01", description: 'SHOP "A", Sandton', reference: "", amount: -5 }])
    expect(csv).toBe('Date,Description,Reference,Amount\n2026-03-01,"SHOP ""A"", Sandton","",-5.00')
  })
  it("encodes as UTF-8 base64", () => { expect(atob(utf8ToBase64("a"))).toBe("a"); expect(utf8ToBase64("é")).toBe("w6k=") })
})
