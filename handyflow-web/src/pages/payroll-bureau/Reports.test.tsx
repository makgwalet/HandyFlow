// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup, within } from "@testing-library/react"

const getReportCatalogue = vi.fn(), runReport = vi.fn(), downloadReport = vi.fn(), getClients = vi.fn()
vi.mock("../../api/payrollBureau.api", () => ({
  payrollBureauApi: {
    getReportCatalogue: () => getReportCatalogue(), runReport: (...a: unknown[]) => runReport(...a),
    downloadReport: (...a: unknown[]) => downloadReport(...a), getClients: (...a: unknown[]) => getClients(...a),
  },
}))
import { BureauReportsPage } from "./Reports"
import { formatCell, defaultRange, paramsProblem } from "./reportHelpers"
import type { Report } from "../../types/payReports.types"

const catalogue = [
  { key: "payroll-cost", title: "Payroll cost by client and run", description: "Cost per run.", dateRange: true, clientFilter: true },
  { key: "leave-balances", title: "Leave balances", description: "Balances.", dateRange: false, clientFilter: true },
]
const report: Report = {
  key: "payroll-cost", title: "Payroll cost by client and run", subtitle: "Pay dates 1 Oct 2026 to 31 Dec 2026",
  columns: [{ key: "client", label: "Client", type: "text" }, { key: "payDate", label: "Pay date", type: "date" }, { key: "net", label: "Net pay", type: "money" }],
  rows: [["Acme", "2026-11-25", 12345.5]], totals: ["Total", null, 12345.5], notes: ["Drafts are left out."], generatedAt: "2026-11-27T08:00:00Z",
}

beforeEach(() => {
  [getReportCatalogue, runReport, downloadReport, getClients].forEach(f => f.mockReset())
  getReportCatalogue.mockResolvedValue(catalogue)
  getClients.mockResolvedValue({ content: [{ id: "c1", tradingName: "Acme" }] })
})
afterEach(cleanup)

describe("report helpers", () => {
  it("formats cells by type", () => {
    expect(formatCell({ key: "a", label: "A", type: "money" }, 1234.5)).toMatch(/^R 1\s234,50$|^R 1\s234\.50$/)
    expect(formatCell({ key: "a", label: "A", type: "days" }, 2)).toBe("2.0")
    expect(formatCell({ key: "a", label: "A", type: "text" }, null)).toBe("")
    expect(formatCell({ key: "a", label: "A", type: "number" }, 3)).toBe("3")
    expect(formatCell({ key: "a", label: "A", type: "date" }, "2026-11-25")).toContain("2026")
  })
  it("defaults to three months ending this month", () => {
    expect(defaultRange(new Date(2026, 10, 27))).toEqual({ from: "2026-09-01", to: "2026-11-30" })
  })
  it("checks the range only when the report needs one", () => {
    expect(paramsProblem({}, false)).toBeNull()
    expect(paramsProblem({ from: "2026-02-01", to: "2026-01-01" }, true)).toBeTruthy()
    expect(paramsProblem({ from: "2026-01-01", to: "2026-02-01" }, true)).toBeNull()
  })
})

describe("BureauReportsPage", () => {
  it("keeps the buttons off until a report is chosen", async () => {
    render(<BureauReportsPage />)
    const run = (await screen.findByRole("button", { name: "Run report" })) as HTMLButtonElement
    expect(run.disabled).toBe(true)
  })
  it("runs a report with the range and client, and shows rows, totals and notes", async () => {
    runReport.mockResolvedValue(report)
    render(<BureauReportsPage />)
    const select = await screen.findByLabelText("Report")
    await waitFor(() => expect(within(select).getAllByRole("option").length).toBeGreaterThan(1))
    fireEvent.change(select, { target: { value: "payroll-cost" } })
    fireEvent.change(await screen.findByLabelText("From"), { target: { value: "2026-10-01" } })
    fireEvent.change(screen.getByLabelText("To"), { target: { value: "2026-12-31" } })
    const client = screen.getByLabelText("Client")
    await waitFor(() => expect(within(client).getAllByRole("option").length).toBeGreaterThan(1))
    fireEvent.change(client, { target: { value: "c1" } })
    fireEvent.click(screen.getByRole("button", { name: "Run report" }))
    await waitFor(() => expect(runReport).toHaveBeenCalledWith("payroll-cost", { from: "2026-10-01", to: "2026-12-31", clientId: "c1" }))
    expect((await screen.findAllByText("Acme")).length).toBe(2) // the client choice and the row
    expect(screen.getByText("Total")).toBeTruthy()
    expect(screen.getByText("Drafts are left out.")).toBeTruthy()
  })
  it("does not send dates for a report without a range", async () => {
    runReport.mockResolvedValue({ ...report, key: "leave-balances", rows: [] })
    render(<BureauReportsPage />)
    fireEvent.change(await screen.findByLabelText("Report"), { target: { value: "leave-balances" } })
    expect(screen.queryByLabelText("From")).toBeNull()
    fireEvent.click(screen.getByRole("button", { name: "Run report" }))
    await waitFor(() => expect(runReport).toHaveBeenCalledWith("leave-balances", {}))
    expect(await screen.findByText("Nothing to show for these choices.")).toBeTruthy()
  })
  it("shows the server's message when the report cannot run", async () => {
    runReport.mockRejectedValue({ response: { data: { message: "That range has more than 1500 runs." } } })
    render(<BureauReportsPage />)
    fireEvent.change(await screen.findByLabelText("Report"), { target: { value: "payroll-cost" } })
    fireEvent.click(screen.getByRole("button", { name: "Run report" }))
    expect(await screen.findByText("That range has more than 1500 runs.")).toBeTruthy()
  })
  it("downloads a CSV with the same choices", async () => {
    downloadReport.mockResolvedValue(new Blob(["x"]))
    Object.assign(window.URL, { createObjectURL: vi.fn(() => "blob:x"), revokeObjectURL: vi.fn() })
    render(<BureauReportsPage />)
    fireEvent.change(await screen.findByLabelText("Report"), { target: { value: "leave-balances" } })
    fireEvent.click(screen.getByRole("button", { name: "Download CSV" }))
    await waitFor(() => expect(downloadReport).toHaveBeenCalledWith("leave-balances", "csv", {}))
  })
})
