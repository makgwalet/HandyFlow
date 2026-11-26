// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup, within } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"

const getDashboard = vi.fn()
const getBureauRuns = vi.fn()
const getBureauDeadlines = vi.fn()
const getBureauFeeNotes = vi.fn()
const getClients = vi.fn()
vi.mock("../../api/payrollBureau.api", () => ({
  payrollBureauApi: {
    getDashboard: (...a: unknown[]) => getDashboard(...a),
    getBureauRuns: (...a: unknown[]) => getBureauRuns(...a),
    getBureauDeadlines: (...a: unknown[]) => getBureauDeadlines(...a),
    getBureauFeeNotes: (...a: unknown[]) => getBureauFeeNotes(...a),
    getClients: (...a: unknown[]) => getClients(...a),
  },
}))
import { BureauApp } from "./BureauApp"
import { daysLabel, shortMoney, monthName } from "./bureauHelpers"

const dash = {
  today: "2026-11-26", activeClients: 4, newClientsThisMonth: 1, employees: 120,
  payrollThisMonth: 1240000, payrollLastMonth: 1140000, payrollChangePercent: 8.8,
  runsCompleted: 2, runsInProgress: 1, clientsWithoutRun: 1, complianceRate: 91.7, deadlinesChecked: 12,
  attention: { runsAwaitingClient: 1, runsOpenPastPayDate: 0, unbilledRuns: 2, overdueFeeNotes: 0, overdueFeeNotesAmount: 0, overdueDeadlines: 1 },
  upcomingDeadlines: [{ id: "d1", clientId: "c1", clientName: "Fastfood CC", type: "EMP201", periodYear: 2026, periodMonth: 12, dueDate: "2026-12-07", status: "PENDING", daysLeft: 11 }],
  months: [{ month: "2026-10", revenue: 1000, cost: 300, profit: 700 }, { month: "2026-11", revenue: 1500, cost: 400, profit: 1100 }],
  clients: [{ clientId: "c1", clientName: "Fastfood CC", payFrequency: "MONTHLY", employees: 3, lastPayDate: "2026-11-25", lastRunStatus: "FINALISED", revenueLast12Months: 900, health: "ON_TRACK" }],
}

beforeEach(() => {
  [getDashboard, getBureauRuns, getBureauDeadlines, getBureauFeeNotes, getClients].forEach(f => f.mockReset())
  getDashboard.mockResolvedValue(dash)
  getClients.mockResolvedValue({ content: [] })
})
afterEach(cleanup)

const open = (url = "/payroll-bureau") => render(<MemoryRouter initialEntries={[url]}><BureauApp /></MemoryRouter>)

describe("bureau dashboard", () => {
  it("opens on the dashboard with the key figures and what needs attention", async () => {
    open()
    expect(await screen.findByText("120")).toBeTruthy()
    expect(screen.getByText("R 1,24m")).toBeTruthy()
    expect(screen.getByText("91.7%")).toBeTruthy()
    expect(screen.getByText(/1 SARS deadline overdue/)).toBeTruthy()
    expect(screen.getByText(/2 finalised runs not invoiced yet/)).toBeTruthy()
    expect(screen.getByText("In 11 days")).toBeTruthy()
  })
  it("says so when nothing needs attention", async () => {
    getDashboard.mockResolvedValue({ ...dash, attention: { ...dash.attention, runsAwaitingClient: 0, unbilledRuns: 0, overdueDeadlines: 0 } })
    open()
    expect(await screen.findByText("Nothing needs attention right now.")).toBeTruthy()
  })
})

describe("bureau menu", () => {
  it("switches to the runs page and loads the runs", async () => {
    getBureauRuns.mockResolvedValue([{ id: "r1", clientId: "c1", clientName: "Fastfood CC", runNumber: "PR-001", periodStart: "2026-11-01", periodEnd: "2026-11-30", payDate: "2026-11-25", status: "FINALISED", employees: 3, gross: 65000, net: 50000, billed: false }])
    open()
    await screen.findByText("120")
    fireEvent.click(within(screen.getByRole("navigation", { name: "Payroll Bureau" })).getByRole("button", { name: "Payroll runs" }))
    expect(await screen.findByText("PR-001")).toBeTruthy()
    expect(screen.getByText("Not invoiced")).toBeTruthy()
  })
  it("shows overdue deadlines on the compliance page", async () => {
    getBureauDeadlines.mockResolvedValue([{ id: "d1", clientId: "c1", clientName: "Fastfood CC", type: "EMP501_INTERIM", periodYear: 2026, periodMonth: null, dueDate: "2026-10-30", status: "PENDING", daysLeft: -27 }])
    open("/payroll-bureau?view=compliance")
    expect(await screen.findByText("EMP501 interim")).toBeTruthy()
    expect(screen.getByText("Overdue 27 days")).toBeTruthy()
  })
  it("totals the invoices on the billing page and greys out cancelled ones", async () => {
    getBureauFeeNotes.mockResolvedValue([
      { id: "f1", clientId: "c1", clientName: "Fastfood CC", invoiceNumber: "PFN00001", invoiceDate: "2026-11-20", dueDate: "2026-12-20", total: 1000, balance: 400, status: "PARTIAL", overdue: false },
      { id: "f2", clientId: "c1", clientName: "Fastfood CC", invoiceNumber: "PFN00002", invoiceDate: "2026-11-21", dueDate: "2026-12-21", total: 5000, balance: 5000, status: "CANCELLED", overdue: false },
    ])
    open("/payroll-bureau?view=billing")
    expect(await screen.findByText("PFN00002")).toBeTruthy()
    // Invoiced counts only the live note (1 000); the cancelled 5 000 is left out of the totals.
    await waitFor(() => expect(screen.getAllByText(/R\s1\D?000,00|R\s1,000\.00/).length).toBeGreaterThan(0))
    expect(screen.queryByText(/6\D?000,00|6,000\.00/)).toBeNull()
  })
})

describe("helpers", () => {
  it("labels days, money and months", () => {
    expect(daysLabel(0)).toBe("Today")
    expect(daysLabel(1)).toBe("In 1 day")
    expect(daysLabel(-1)).toBe("Overdue 1 day")
    expect(shortMoney(1240000)).toBe("R 1,24m")
    expect(shortMoney(340000)).toBe("R 340k")
    expect(shortMoney(950)).toBe("R 950")
    expect(monthName("2026-11")).toMatch(/Nov/)
  })
})
