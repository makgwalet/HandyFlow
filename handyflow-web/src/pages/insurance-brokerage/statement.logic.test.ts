import { describe, expect, it } from "vitest"
import { readFileSync } from "node:fs"
import { KINDS, STATEMENT_NOTE, lastCompleteMonth, lineLabel, monthProblem, statementCsv, statementFileName, statementRows, type Statement } from "./statement.logic"

const S: Statement = {
  month: "2026-11", from: "2026-11-01", to: "2026-11-30", adviserUserId: "u1", adviserName: "Thandi M",
  lines: [
    { policyId: "p1", policyNumber: "POL-1", insurer: "Santam", client: "Acme", amounts: { INSURER_COMMISSION: 140, CLIENT_COMMISSION_PAID: 0, FEE_PAID: 0, CLAWBACK: 10 } },
    { policyId: null, policyNumber: null, insurer: null, client: null, amounts: { INSURER_COMMISSION: 0, CLIENT_COMMISSION_PAID: 0, FEE_PAID: 20, CLAWBACK: 0 } },
  ],
  totals: { INSURER_COMMISSION: 140, CLIENT_COMMISSION_PAID: 0, FEE_PAID: 20, CLAWBACK: 10 },
}

describe("statement month", () => {
  it("accepts a real month and refuses anything else", () => {
    expect(monthProblem("2026-12")).toBeNull()
    for (const bad of ["", "2026-13", "2026-00", "2026-1", "26-12", "2026-12-01", "1999-12", "2101-01"]) expect(monthProblem(bad), bad).not.toBeNull()
  })
  it("starts on the latest complete month, across a year end", () => {
    expect(lastCompleteMonth("2026-12-23")).toBe("2026-11")
    expect(lastCompleteMonth("2027-01-05")).toBe("2026-12")
    expect(lastCompleteMonth("2026-03-31")).toBe("2026-02")
  })
})

describe("statement lines", () => {
  it("names a line by its policy number, or says it is not tied to a policy", () => {
    expect(lineLabel(S.lines[0])).toBe("POL-1")
    expect(lineLabel(S.lines[1])).toBe("Not tied to a policy")
  })
  it("shows no single figure that mixes commission with clawbacks", () => expect(readFileSync(`${process.cwd()}/src/pages/insurance-brokerage/StatementTab.tsx`, "utf8")).not.toContain("add up to"))
  it("lists four kinds in a fixed order", () => expect(KINDS.map(([k]) => k)).toEqual(["INSURER_COMMISSION", "CLIENT_COMMISSION_PAID", "FEE_PAID", "CLAWBACK"]))
})

describe("statement CSV", () => {
  it("has a header, a line per policy, a total row and the note", () => {
    const rows = statementRows(S)
    expect(rows[0]).toEqual(["Adviser statement", "2026-11"])
    expect(rows[1]).toEqual(["Adviser", "Thandi M"])
    expect(rows[5]).toEqual(["Policy", "Insurer", "Client", "Insurer commission", "Commission paid by clients", "Fees paid", "Clawbacks"])
    expect(rows[6]).toEqual(["POL-1", "Santam", "Acme", 140, 0, 0, 10])
    expect(rows[8]).toEqual(["Total", "", "", 140, 0, 20, 10])
    expect(rows[rows.length - 1]).toEqual([STATEMENT_NOTE])
  })
  it("leaves the client column out when the server sent no client names", () => {
    const own: Statement = { ...S, lines: S.lines.map(({ client: _c, ...rest }) => rest) }
    expect(statementRows(own)[5]).toEqual(["Policy", "Insurer", "Insurer commission", "Commission paid by clients", "Fees paid", "Clawbacks"])
    expect(statementCsv(own)).not.toContain("Acme")
  })
  it("stops a cell that starts like a formula from running in a spreadsheet", () => {
    const evil: Statement = { ...S, adviserName: "=HYPERLINK(\"x\")", lines: [{ ...S.lines[0], policyNumber: "+cmd" }] }
    const csv = statementCsv(evil)
    expect(csv).toContain("'=HYPERLINK")
    expect(csv).toContain("'+cmd")
  })
  it("names the file by month only, never by the adviser", () => expect(statementFileName(S)).toBe("adviser-statement-2026-11.csv"))
})

describe("the statement screen", () => {
  const tab = readFileSync(`${process.cwd()}/src/pages/insurance-brokerage/StatementTab.tsx`, "utf8")
  const page = readFileSync(`${process.cwd()}/src/pages/insurance-brokerage/InsuranceBrokeragePage.tsx`, "utf8")
  const nav = readFileSync(`${process.cwd()}/src/navigation/moduleSections.ts`, "utf8")
  it("only lets people who see every client pick an adviser, and only asks for another adviser then", () => {
    expect(tab).toContain('usePermissions(["INSURANCEBROKERAGE_ADMIN", "INSURANCEBROKERAGE_VIEW_ALL"])')
    expect(tab).toContain("seesAll && who ? { month, adviserUserId: who } : { month }")
  })
  it("shows the note and offers the CSV", () => {
    expect(tab).toContain("STATEMENT_NOTE")
    expect(tab).toContain("statementCsv(")
  })
  it("is a section anyone with module access can open", () => {
    expect(page).toContain('case "adviserstatement"')
    expect(nav).toMatch(/id: 'adviserstatement'[^\n]*INSURANCEBROKERAGE_READ[^\n]*INSURANCEBROKERAGE_VIEW_ALL/)
  })
})
