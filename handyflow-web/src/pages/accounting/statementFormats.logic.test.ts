import { describe, expect, it } from "vitest"
import { detectFormat, ofxDate, parseOfx, parseQif, qifDateOrder, readStatement } from "./statementFormats.logic"
import { detectColumns, prepare } from "./statementImport.logic"

const SGML = `OFXHEADER:100
DATA:OFXSGML
VERSION:102

<OFX>
<BANKMSGSRSV1><STMTTRNRS><STMTRS>
<BANKTRANLIST>
<STMTTRN>
<TRNTYPE>DEBIT
<DTPOSTED>20261015120000.000[+2:SAST]
<TRNAMT>-5000.00
<FITID>2026101501
<NAME>RENT
<MEMO>OFFICE RENT OCT
</STMTTRN>
<STMTTRN>
<TRNTYPE>CREDIT
<DTPOSTED>20261016
<TRNAMT>1500.50
<FITID>2026101602
<CHECKNUM>CHQ77
<NAME>ACME &amp; SONS
</STMTTRN>
<STMTTRN>
<DTPOSTED>bad
<TRNAMT>5
</STMTTRN>
</BANKTRANLIST>
<LEDGERBAL><BALAMT>9999.00</BALAMT></LEDGERBAL>
</STMTRS></STMTTRNRS></BANKMSGSRSV1>
</OFX>`

describe("detectFormat", () => {
  it("tells OFX, QIF and CSV apart by content", () => {
    expect(detectFormat(SGML)).toBe("OFX")
    expect(detectFormat("<?xml version=\"1.0\"?><OFX><STMTTRN></STMTTRN></OFX>")).toBe("OFX")
    expect(detectFormat("!Type:Bank\nD15/10/2026\nT-5\n^\n")).toBe("QIF")
    expect(detectFormat("Date,Description,Amount\n2026-10-15,x,5")).toBe("CSV")
  })
})

describe("OFX", () => {
  it("reads dates in every length banks send", () => {
    expect(ofxDate("20261015")).toBe("2026-10-15")
    expect(ofxDate("20261015120000.000[+2:SAST]")).toBe("2026-10-15")
    expect(ofxDate("2026-10-15")).toBeNull()
    expect(ofxDate("20261315")).toBeNull()
  })
  it("turns SGML transactions into the standard table, joining name and memo, and decoding entities", () => {
    const r = parseOfx(SGML)
    expect(r.table).toEqual([
      ["Date", "Description", "Reference", "Amount"],
      ["2026-10-15", "RENT OFFICE RENT OCT", "2026101501", "-5000.00"],
      ["2026-10-16", "ACME & SONS", "CHQ77", "1500.50"],
    ])
    expect(r.notes).toEqual(["1 transaction in the file had no readable date or amount and was left out"])
  })
  it("reads XML (version 2) with closing tags", () => {
    const xml = "<OFX><STMTTRN><DTPOSTED>20261001</DTPOSTED><TRNAMT>-12.30</TRNAMT><NAME>Shop</NAME><FITID>9</FITID></STMTTRN></OFX>"
    expect(parseOfx(xml).table[1]).toEqual(["2026-10-01", "Shop", "9", "-12.30"])
  })
  it("says so when there are no transactions", () => {
    expect(parseOfx("<OFX></OFX>").notes).toEqual(["No transactions were found in this OFX file"])
  })
  it("flows through the same mapping and preparation as a CSV", () => {
    const t = parseOfx(SGML).table
    const p = prepare(t, detectColumns(t[0]))
    expect(p.rows).toEqual([["2026-10-15", "RENT OFFICE RENT OCT", "2026101501", "-5000.00"], ["2026-10-16", "ACME & SONS", "CHQ77", "1500.50"]])
  })
})

describe("QIF", () => {
  it("reads day-first dates, payee and memo", () => {
    const r = parseQif("!Type:Bank\nD25/10/2026\nT-120.00\nPShop\nMGroceries\nN14\n^\nD26/10/2026\nT50.00\nPEFT\n^\n")
    expect(r.table).toEqual([["Date", "Description", "Reference", "Amount"], ["2026-10-25", "Shop Groceries", "14", "-120.00"], ["2026-10-26", "EFT", "", "50.00"]])
    expect(r.notes).toEqual([])
  })
  it("works out month-first files from a date that can only be month-first", () => {
    expect(qifDateOrder(["10/25/2026", "10/01/2026"])).toBe("MDY")
    expect(parseQif("!Type:Bank\nD10/25/2026\nT-1\n^\nD10/01/2026\nT-2\n^\n").table[2][0]).toBe("2026-10-01")
  })
  it("warns, and reads day-first, when the order cannot be known", () => {
    expect(qifDateOrder(["03/04/2026"])).toBe("AMBIGUOUS")
    const r = parseQif("!Type:Bank\nD03/04/2026\nT-1\n^\n")
    expect(r.table[1][0]).toBe("2026-04-03")
    expect(r.notes[0]).toContain("day/month or month/day")
  })
  it("reads two-digit years and apostrophe years", () => {
    expect(parseQif("!Type:Bank\nD25/10'26\nT-1\n^\n").table[1][0]).toBe("2026-10-25")
    expect(parseQif("!Type:Bank\nD25/10/26\nT-1\n^\n").table[1][0]).toBe("2026-10-25")
  })
  it("leaves out records without a date or amount, and says so", () => {
    const r = parseQif("!Type:Bank\nT-1\n^\nD25/10/2026\nT-2\n^\n")
    expect(r.table.length).toBe(2)
    expect(r.notes.some(n => n.includes("1 transaction"))).toBe(true)
  })
})

describe("readStatement", () => {
  it("falls back to CSV", () => {
    const r = readStatement("Date,Description,Amount\n2026-10-15,x,5\n")
    expect(r.format).toBe("CSV")
    expect(r.table[1]).toEqual(["2026-10-15", "x", "5"])
  })
})

describe("OFX with several accounts", () => {
  const two = `OFXHEADER:100
<OFX><BANKMSGSRSV1>
<STMTTRNRS><STMTRS><BANKACCTFROM><ACCTID>111</ACCTID></BANKACCTFROM><BANKTRANLIST>
<STMTTRN><DTPOSTED>20261001<TRNAMT>-10.00<FITID>a1<NAME>Shop</STMTTRN>
<STMTTRN><DTPOSTED>20261002<TRNAMT>25.00<FITID>a2<NAME>Client</STMTTRN>
</BANKTRANLIST></STMTRS></STMTTRNRS>
<STMTTRNRS><STMTRS><BANKACCTFROM><ACCTID>222</ACCTID></BANKACCTFROM><BANKTRANLIST>
<STMTTRN><DTPOSTED>20261003<TRNAMT>-99.00<FITID>b1<NAME>Rent</STMTTRN>
</BANKTRANLIST></STMTRS></STMTTRNRS>
</BANKMSGSRSV1></OFX>`

  it("reads nothing until an account is chosen, and says so", () => {
    const r = parseOfx(two)
    expect(r.table).toHaveLength(1)
    expect(r.accounts).toEqual([{ id: "111", count: 2 }, { id: "222", count: 1 }])
    expect(r.notes[0]).toContain("holds 2 accounts")
  })

  it("reads only the chosen account's lines", () => {
    const r = parseOfx(two, "222")
    expect(r.table.slice(1).map(l => l[3])).toEqual(["-99.00"])
    expect(parseOfx(two, "111").table).toHaveLength(3)
  })

  it("an account that is not in the file reads nothing", () => {
    expect(parseOfx(two, "999").table).toHaveLength(1)
  })

  it("a one-account file needs no choice and lists no accounts", () => {
    const one = two.replace(/<STMTTRNRS><STMTRS><BANKACCTFROM><ACCTID>222[\s\S]*?<\/STMTTRNRS>\n/, "")
    const r = parseOfx(one)
    expect(r.accounts).toBeUndefined()
    expect(r.table).toHaveLength(3)
  })

  it("a file with no statement wrapper still reads as one account", () => {
    expect(parseOfx("<OFX><STMTTRN><DTPOSTED>20261001<TRNAMT>5.00<FITID>x</STMTTRN></OFX>").table).toHaveLength(2)
  })

  it("is passed through readStatement", () => {
    expect(readStatement(two, "111").table).toHaveLength(3)
    expect(readStatement(two).accounts).toHaveLength(2)
  })
})
