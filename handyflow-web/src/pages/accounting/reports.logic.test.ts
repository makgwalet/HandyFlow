import { describe, expect, it } from "vitest"
import { fromLabel, isAsAt, reportHint, toLabel } from "./reports.logic"

describe("report date labels", () => {
  it("treats the balance sheet and trial balance as as-at reports", () => {
    expect(isAsAt("balance-sheet")).toBe(true)
    expect(isAsAt("trial-balance")).toBe(true)
    expect(isAsAt("profit-and-loss")).toBe(false)
  })

  it("keeps From and To for the profit and loss", () => {
    expect(fromLabel("profit-and-loss")).toBe("From")
    expect(toLabel("profit-and-loss")).toBe("To")
    expect(reportHint("profit-and-loss")).toBeNull()
  })

  it("asks for the financial year start and an as-at date on position reports", () => {
    for (const kind of ["balance-sheet", "trial-balance"] as const) {
      expect(fromLabel(kind)).toBe("Financial year starts")
      expect(toLabel(kind)).toBe("As at")
      expect(reportHint(kind)).toContain("Retained Earnings")
    }
  })
})

import { reportCsvRows, reportFileBase } from "./reports.logic"

describe("report export", () => {
  const pl = { fromDate: "2026-01-01", toDate: "2026-03-31", netResult: 700,
    sections: [{ title: "Income", total: 1000, lines: [{ accountCode: "4000", accountName: "Revenue", amount: 1000 }] },
               { title: "Expenses", total: 300, lines: [{ accountCode: "5000", accountName: "Rent, offices", amount: 300 }] }] }

  it("lists every line and section total, then the bottom line", () => {
    expect(reportCsvRows("profit-and-loss", pl)).toEqual([
      ["Profit and Loss"],
      ["Period", "2026-01-01 to 2026-03-31"],
      [],
      ["Section", "Code", "Account", "Amount"],
      ["Income", "4000", "Revenue", 1000],
      ["Total Income", "", "", 1000],
      ["Expenses", "5000", "Rent, offices", 300],
      ["Total Expenses", "", "", 300],
      [],
      ["Net profit", "", "", 700],
    ])
  })

  it("adds debit and credit columns when the report has them, and says as at for a position", () => {
    const tb = { fromDate: "2026-01-01", toDate: "2026-03-31", netResult: 0,
      sections: [{ title: "All Accounts", total: 50, lines: [{ accountCode: "1100", accountName: "Bank", amount: 50, grossDebit: 50, grossCredit: 0 }] }] }
    const rows = reportCsvRows("trial-balance", tb)
    expect(rows[1]).toEqual(["As at", "2026-03-31"])
    expect(rows[3]).toEqual(["Section", "Code", "Account", "Amount", "Debit", "Credit"])
    expect(rows[4]).toEqual(["All Accounts", "1100", "Bank", 50, 50, 0])
    expect(rows[rows.length - 1]).toEqual(["Net difference", "", "", 0])
  })

  it("names the file by period or as-at date", () => {
    expect(reportFileBase("profit-and-loss", "2026-01-01", "2026-03-31")).toBe("profit-and-loss-2026-01-01-to-2026-03-31")
    expect(reportFileBase("balance-sheet", "2026-01-01", "2026-03-31")).toBe("balance-sheet-as-at-2026-03-31")
  })
})

import { compareSections, comparativeCsvRows, percentChange } from "./reports.logic"

describe("comparative profit and loss", () => {
  const cur = { fromDate: "2026-03-01", toDate: "2026-03-31", netResult: 700,
    sections: [{ title: "Income", total: 1000, lines: [{ accountCode: "4000", accountName: "Revenue", amount: 1000 }] },
               { title: "Expenses", total: 300, lines: [{ accountCode: "5000", accountName: "Rent", amount: 300 }] }] }
  const prev = { fromDate: "2026-01-29", toDate: "2026-02-28", netResult: 400,
    sections: [{ title: "Income", total: 800, lines: [{ accountCode: "4000", accountName: "Revenue", amount: 500 }, { accountCode: "4100", accountName: "Interest", amount: 300 }] },
               { title: "Expenses", total: 400, lines: [{ accountCode: "5000", accountName: "Rent", amount: 400 }] }] }

  it("lines accounts up by code and adds those only in the earlier period", () => {
    const c = compareSections(cur, prev)
    const income = c.sections[0]
    expect(income.rows.map(r => r.accountCode)).toEqual(["4000", "4100"])
    expect(income.rows[1]).toMatchObject({ current: 0, previous: 300, change: -300 })
    expect(income.rows[0]).toMatchObject({ current: 1000, previous: 500, change: 500, percent: 100 })
  })
  it("changes the net profit by current minus previous", () => {
    const c = compareSections(cur, prev)
    expect(c.netChange).toBe(300)
    expect(c.netPercent).toBe(75)
  })
  it("gives no percentage when there was nothing before", () => {
    expect(percentChange(50, 0)).toBeNull()
    expect(percentChange(50, 100)).toBe(-50)
    expect(percentChange(-50, -100)).toBe(50)
  })
  it("exports both periods and the change", () => {
    const rows = comparativeCsvRows("PRIOR_PERIOD", cur, prev)
    expect(rows[1]).toEqual(["Current period", "2026-03-01 to 2026-03-31"])
    expect(rows[2]).toEqual(["Compared with", "2026-01-29 to 2026-02-28"])
    expect(rows[5]).toEqual(["Income", "4000", "Revenue", 1000, 500, 500, 100])
    expect(rows[rows.length - 1]).toEqual(["Net profit", "", "", 700, 400, 300, 75])
  })
})
