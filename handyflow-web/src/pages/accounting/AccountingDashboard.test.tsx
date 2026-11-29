// @vitest-environment jsdom
import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"

// A failed load or PDF download used to go to the console only.
const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a) } }))
import AccountingDashboard from "./AccountingDashboard"

const aging = { current: 0, days1to30: 0, days31to60: 0, days61to90: 0, over90: 0, total: 0, lines: [] }
const monthly = [{ year: 2026, month: 10, monthLabel: "Oct", revenue: 100, expenses: 40, netProfit: 60 }]

beforeEach(() => {
  get.mockReset()
  get.mockImplementation((url: string) => {
    if (url.includes("monthly-summary")) return Promise.resolve({ data: { data: monthly } })
    if (url.includes("ar-aging") && !url.includes("pdf")) return Promise.resolve({ data: { data: aging } })
    if (url.endsWith("/setup")) return Promise.resolve({ data: { data: { currentFinancialYearStart: "2026-03-01" } } })
    return Promise.reject(new Error("pdf failed"))
  })
})
afterEach(cleanup)

describe("AccountingDashboard", () => {
  it("uses the company's financial year start for the downloads", async () => {
    render(<AccountingDashboard />)
    expect((await screen.findByText(/Year to date: 2026-03-01 to/)).textContent).toMatch(/2026-03-01/)
  })

  it("falls back to January when the set-up cannot be read", async () => {
    get.mockImplementation((url: string) => {
      if (url.includes("monthly-summary")) return Promise.resolve({ data: { data: monthly } })
      if (url.includes("ar-aging")) return Promise.resolve({ data: { data: aging } })
      return Promise.reject(new Error("no"))
    })
    render(<AccountingDashboard />)
    expect((await screen.findByText(/Year to date: \d{4}-01-01 to/)).textContent).toBeTruthy()
  })

  it("tells the person when a PDF fails", async () => {
    render(<AccountingDashboard />)
    fireEvent.click(await screen.findByText("Profit & Loss", { selector: "span" }))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/Profit & Loss: The PDF could not be created/))
  })

  it("shows a message instead of an empty dashboard when loading fails", async () => {
    get.mockImplementation(() => Promise.reject(new Error("down")))
    render(<AccountingDashboard />)
    expect((await screen.findByRole("alert")).textContent).toMatch(/could not be loaded/)
  })

  it("shows the ledger's figures when they load, and a loss as a loss", async () => {
    get.mockImplementation((url: string) => {
      if (url.includes("monthly-summary")) return Promise.resolve({ data: { data: monthly } })
      if (url.includes("ar-aging")) return Promise.resolve({ data: { data: { ...aging, total: 999 } } })
      if (url.includes("dashboard/position")) return Promise.resolve({ data: { data: { asAt: "2026-11-29", yearStart: "2026-03-01", netProfitYearToDate: -1500, receivable: 2500,
        vatPayable: -200, bankTotal: 8000, banks: [{ bankAccountId: "b", name: "Cheque", ledgerBalance: 8000 }], draftJournals: 3, openPostingProblems: 2 } } })
      return Promise.resolve({ data: { data: { currentFinancialYearStart: "2026-03-01" } } })
    })
    render(<AccountingDashboard />)
    expect((await screen.findByText("Net Profit (year to date)")).textContent).toBeTruthy()
    expect(screen.getByText(/R -1[  ,]?500/)).toBeTruthy()
    expect(screen.getByText(/R 2[  ,]?500/)).toBeTruthy()
    expect(screen.getByText("VAT refund due")).toBeTruthy()
    expect(screen.getByText("Drafts awaiting posting")).toBeTruthy()
    expect(screen.getByText("3")).toBeTruthy()
    expect(screen.getByText("2")).toBeTruthy()
    expect(screen.queryByText(/R 999/)).toBeNull()
  })

  it("keeps the older figures when the ledger figures cannot be read", async () => {
    render(<AccountingDashboard />)
    expect((await screen.findByText("Net Profit")).textContent).toBeTruthy()
    expect(screen.queryByText("Bank balances")).toBeNull()
  })
})
