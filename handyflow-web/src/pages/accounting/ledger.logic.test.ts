import { describe, expect, it } from "vitest"
import { drCr, ledgerCsvRows, ledgerFileBase, postingCount, type GeneralLedger } from "./ledger.logic"

const gl: GeneralLedger = {
  accountCode: "1000", accountName: "Bank", accountType: "ASSET", active: true, from: "2026-01-01", to: "2026-01-31",
  broughtForward: 100, totalDebit: 50, totalCredit: 30, closing: 120,
  lines: [
    { journalEntryId: "a", entryNumber: "JE-1", entryDate: "2026-01-02", description: "Sale", lineDescription: null, debit: 50, credit: null, balance: 150 },
    { journalEntryId: "b", entryNumber: "JE-2", entryDate: "2026-01-03", description: "Fee", lineDescription: "Bank fee", debit: null, credit: 30, balance: 120 },
  ],
}

describe("general ledger", () => {
  it("shows a debit balance as Dr and a credit balance as Cr", () => {
    expect(drCr(120)).toMatch(/^R 120,00 Dr$/)
    expect(drCr(-5.5)).toMatch(/^R 5,50 Cr$/)
  })
  it("exports brought forward, every line, and the closing balance", () => {
    const rows = ledgerCsvRows(gl)
    expect(rows[4]).toEqual(["2026-01-01", "", "Brought forward", null, null, 100])
    expect(rows[5]).toEqual(["2026-01-02", "JE-1", "Sale", 50, null, 150])
    expect(rows[6][2]).toBe("Bank fee")
    expect(rows[rows.length - 1]).toEqual(["2026-01-31", "", "Closing balance", 50, 30, 120])
  })
  it("names the file after the account and dates", () => {
    expect(ledgerFileBase(gl)).toBe("general-ledger-1000-2026-01-01-to-2026-01-31")
  })
})

describe("postingCount", () => {
  it("does not count a year-end transfer row", () => {
    const withTransfer: GeneralLedger = { ...gl, lines: [...gl.lines, { journalEntryId: null, entryNumber: null, entryDate: "2026-01-31",
      description: "Transferred to retained earnings", lineDescription: null, debit: null, credit: 5, balance: 0 }] }
    expect(postingCount(withTransfer)).toBe(gl.lines.length)
    expect(ledgerCsvRows(withTransfer).some(r => r[2] === "Transferred to retained earnings" && r[1] === "")).toBe(true)
  })
})
