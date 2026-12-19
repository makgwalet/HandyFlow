import { describe, expect, it } from "vitest"
import { MAX_UPLOAD_LINES, NO_COLUMN, buildLines, guessColumns, parseAmount, parseCsv, uploadProblem } from "./statementCsv.logic"

describe("parseCsv", () => {
  it("reads commas, quotes and doubled quotes", () => {
    expect(parseCsv('a,b\n"x, y","say ""hi"""\n')).toEqual([["a", "b"], ["x, y", 'say "hi"']])
  })
  it("reads semicolons and tabs and drops a byte-order mark and blank rows", () => {
    expect(parseCsv("\uFEFFa;b\r\n1;2\r\n\r\n3;4")).toEqual([["a", "b"], ["1", "2"], ["3", "4"]])
    expect(parseCsv("a\tb\n1\t2")).toEqual([["a", "b"], ["1", "2"]])
  })
  it("keeps a line break inside quotes", () => {
    expect(parseCsv('a,b\n"x\ny",2')).toEqual([["a", "b"], ["x\ny", "2"]])
  })
  it("prefers commas when commas and semicolons tie", () => {
    expect(parseCsv("a;b,c\n1;2,3")).toEqual([["a;b", "c"], ["1;2", "3"]])
  })
  it("keeps the last row without a final line break", () => {
    expect(parseCsv("a,b\n1,2")).toHaveLength(2)
  })
})

describe("parseAmount", () => {
  it.each([
    ["100", 100], ["1,234.50", 1234.5], ["1 234,50", 1234.5], ["R1 234,50", 1234.5], ["1.234,50", 1234.5],
    ["12,5", 12.5], ["1,234", 1234], ["(120.00)", -120], ["-120", -120], ["120-", -120], ["+5", 5], ["0.005", 0.01],
  ])("%s", (raw, want) => expect(parseAmount(raw)).toBe(want))
  it.each(["", " ", "abc", "1.2.3", "12a", "--5"])("refuses %j", raw => expect(parseAmount(raw)).toBeNull())
})

describe("guessColumns", () => {
  it("finds the columns from the header words", () => {
    expect(guessColumns(["Policy No", "Client name", "Commission"])).toEqual({ policy: 0, description: 1, amount: 2 })
  })
  it("also finds amount, value, total and paid headings", () => {
    for (const h of ["Amount", "Value", "Total", "Paid"]) expect(guessColumns(["x", h]).amount).toBe(1)
  })
  it("says -1 when a column is not found", () => {
    expect(guessColumns(["x", "y"])).toEqual({ policy: NO_COLUMN, description: NO_COLUMN, amount: NO_COLUMN })
  })
})

describe("buildLines", () => {
  const rows = [["Policy", "Desc", "Amt"], ["P1", "Premium", "10.00"], ["P2", "", "(5.00)"], ["P3", "x", ""], ["P4", "x", "abc"], ["P5", "x", "0"], ["", "", "7"]]
  const map = { policy: 0, description: 1, amount: 2 }
  it("skips the header, keeps charge backs and lists unusable rows with their place in the file", () => {
    const b = buildLines(rows, map, true)
    expect(b.lines).toEqual([
      { policyNumber: "P1", description: "Premium", amount: 10 },
      { policyNumber: "P2", description: null, amount: -5 },
      { policyNumber: null, description: null, amount: 7 },
    ])
    expect(b.skipped).toEqual([
      { row: 4, reason: "No amount" }, { row: 5, reason: "The amount is not a number" }, { row: 6, reason: "The amount is zero" },
    ])
  })
  it("treats the first row as data when there is no header", () => {
    expect(buildLines(rows, map, false).skipped[0]).toEqual({ row: 1, reason: "The amount is not a number" })
  })
  it("skips a policy number over 60 characters and a description over 200", () => {
    const long = buildLines([["x".repeat(61), "d", "1"], ["p", "d".repeat(201), "1"], ["x".repeat(60), "d".repeat(200), "1"]], map, false)
    expect(long.skipped.map(s => s.reason)).toEqual(["The policy number is too long", "The description is too long"])
    expect(long.lines).toHaveLength(1)
  })
  it("leaves a column that was not chosen empty", () => {
    expect(buildLines([["5"]], { policy: NO_COLUMN, description: NO_COLUMN, amount: 0 }, false).lines).toEqual([{ policyNumber: null, description: null, amount: 5 }])
  })
  it("flags more than the limit and keeps the limit", () => {
    const many = Array.from({ length: MAX_UPLOAD_LINES + 1 }, () => ["P", "d", "1"])
    const b = buildLines(many, map, false)
    expect(b.lines).toHaveLength(MAX_UPLOAD_LINES)
    expect(b.tooMany).toBe(true)
    expect(buildLines(many.slice(0, MAX_UPLOAD_LINES), map, false).tooMany).toBe(false)
  })
})

describe("uploadProblem", () => {
  const ok = { lines: [{ policyNumber: null, description: null, amount: 1 }], tooMany: false }
  it("says what is missing", () => {
    expect(uploadProblem({ policy: 0, description: 1, amount: NO_COLUMN }, ok)).toBe("Choose the amount column")
    expect(uploadProblem({ policy: 0, description: 1, amount: 2 }, { ...ok, tooMany: true })).toContain("at most 500")
    expect(uploadProblem({ policy: 0, description: 1, amount: 2 }, { lines: [], tooMany: false })).toBe("No usable lines found with these columns")
    expect(uploadProblem({ policy: 0, description: 1, amount: 2 }, ok)).toBeNull()
  })
})
