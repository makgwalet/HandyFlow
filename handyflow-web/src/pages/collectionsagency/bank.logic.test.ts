import { describe, it, expect } from "vitest"
import { parseStatement, canMatch, statusLabel, differenceSentence, type BankLine } from "./bank.logic"

const line = (o: Partial<BankLine> = {}): BankLine => ({ id: "1", date: "2026-12-01", description: "x", reference: null, amount: 100, status: "UNMATCHED", matchKind: null, ignoreReason: null, matched: null, suggestionKind: null, suggestion: null, reason: null, ...o })

describe("parseStatement", () => {
  it("reads an amount column and keeps debits negative", () => {
    const r = parseStatement("Date,Description,Reference,Amount\n2026-12-01,EFT Smith,INV-100,1500.00\n02/12/2026,Bank fee,,-45.50")
    expect(r.lines).toEqual([
      { date: "2026-12-01", description: "EFT Smith", reference: "INV-100", amount: 1500 },
      { date: "2026-12-02", description: "Bank fee", reference: "", amount: -45.5 },
    ])
  })
  it("reads separate credit and debit columns", () => {
    const r = parseStatement("Date;Narrative;Credit;Debit\n2026-12-01;Deposit;200,00;\n2026-12-02;Fee;;10,00")
    expect(r.lines.map(l => l.amount)).toEqual([200, -10])
  })
  it("names missing columns and leaves out bad rows with a note", () => {
    expect(parseStatement("Description\nx").missing).toEqual(["date", "amount (or credit and debit)"])
    const r = parseStatement("Date,Amount\nnot a date,5\n2026-12-01,abc\n2026-12-01,5")
    expect(r.lines).toHaveLength(1)
    expect(r.rowNotes.map(n => n.row)).toEqual([2, 3])
  })
  it("returns nothing for an empty file", () => { expect(parseStatement("").lines).toEqual([]) })
})

describe("labels", () => {
  it("only unmatched credits can be matched", () => {
    expect(canMatch(line())).toBe(true)
    expect(canMatch(line({ amount: -5 }))).toBe(false)
    expect(canMatch(line({ status: "MATCHED" }))).toBe(false)
  })
  it("describes each state", () => {
    expect(statusLabel(line({ status: "MATCHED", matchKind: "AUTO" }))).toBe("Matched automatically")
    expect(statusLabel(line({ status: "MATCHED", matchKind: "MANUAL" }))).toBe("Matched by hand")
    expect(statusLabel(line({ status: "IGNORED" }))).toBe("Not a debtor payment")
    expect(statusLabel(line({ amount: -1 }))).toBe("Money out (not checked)")
  })
  it("states the difference in words", () => {
    const s = (d: number) => ({ balances: { ledgerHeld: 0, bankBalance: 0, difference: d }, unmatchedCredits: 0, receiptsWithoutBankLine: 0, unmatchedCreditCount: 0, receiptsWithoutBankLineCount: 0 })
    expect(differenceSentence(s(0))).toMatch(/equals/)
    expect(differenceSentence(s(50))).toMatch(/more than/)
    expect(differenceSentence(s(-50))).toMatch(/less than/)
  })
})
