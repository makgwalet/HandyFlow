// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { TimeReportPanel } from "./TimeReportPanel"
import { reportPeriodProblem, timeReportCsv } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const eng = (o: any = {}) => ({ reference: "ENG-0001", name: "FY26, audit", clientName: "Acme", status: "FIELDWORK", budgetHours: 100, budgetFee: 50000, hoursInPeriod: 40, billableInPeriod: 30, hoursToDate: 120, usedPercent: 120, overBudget: true, lastEntry: "2026-12-01", ...o })
const rep = (o: any = {}) => ({ totalHoursInPeriod: 40, totalBillableInPeriod: 30, engagements: [eng()], people: [{ name: "Thandi N", hoursInPeriod: 40, billableInPeriod: 30, engagements: 1 }], ...o })

describe("report helpers", () => {
  it("checks the period like the server does", () => {
    expect(reportPeriodProblem("", "")).toBeNull()
    expect(reportPeriodProblem("2026-01-01", "2026-12-31")).toBeNull()
    expect(reportPeriodProblem("2026-01-01", "")).not.toBeNull()
    expect(reportPeriodProblem("2026-06-01", "2026-05-01")).not.toBeNull()
  })
  it("writes one quoted line per engagement and no value of time", () => {
    const lines = timeReportCsv([eng()]).split("\n")
    expect(lines.length).toBe(2)
    expect(lines[0]).toBe("Reference,Engagement,Client,Status,Budget hours,Fee budget,Hours in period,Billable in period,Hours to date,Used of budget (%),Over budget,Last entry")
    expect(lines[1]).toBe('ENG-0001,"FY26, audit",Acme,FIELDWORK,100,50000,40,30,120,120,yes,2026-12-01')
  })
})

describe("TimeReportPanel", () => {
  beforeEach(() => api.get.mockReset())
  afterEach(() => cleanup())

  it("shows hours against budget and flags an engagement over budget", async () => {
    api.get.mockImplementation(() => Promise.resolve({ data: { data: rep() } }))
    wrap(<TimeReportPanel />)
    await screen.findByText("120% over budget")
    expect(screen.getByText(/40 hours in the period, 30 billable/)).toBeTruthy()
    expect(screen.getByText(/Thandi N · 40 hours \(30 billable\) on 1 engagement/)).toBeTruthy()
    expect(screen.getByText("Download as CSV")).toBeTruthy()
    expect(api.get).toHaveBeenCalledWith("/api/v1/audit-practice/time-report", { params: {} })
  })

  it("runs for a period and refuses half a period", async () => {
    api.get.mockImplementation(() => Promise.resolve({ data: { data: rep() } }))
    wrap(<TimeReportPanel />)
    await screen.findByText("120% over budget")
    fireEvent.change(screen.getByLabelText("Report from"), { target: { value: "2026-11-01" } })
    expect(screen.getByRole("alert").textContent).toMatch(/both the start and the end/)
    expect((screen.getByText("Run report") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Report to"), { target: { value: "2026-11-30" } })
    fireEvent.click(screen.getByText("Run report"))
    await waitFor(() => expect(api.get).toHaveBeenCalledWith("/api/v1/audit-practice/time-report", { params: { from: "2026-11-01", to: "2026-11-30" } }))
  })

  it("says when there is no budget, and tolerates a reply that is not a report", async () => {
    api.get.mockImplementation(() => Promise.resolve({ data: { data: rep({ engagements: [eng({ budgetHours: null, usedPercent: null, overBudget: false })] }) } }))
    const { unmount } = wrap(<TimeReportPanel />)
    await screen.findByText("no budget")
    unmount(); cleanup()
    api.get.mockImplementation(() => Promise.resolve({ data: { data: { firm: {} } } }))
    wrap(<TimeReportPanel />)
    await waitFor(() => expect(api.get).toHaveBeenCalled())
    expect(screen.queryByText("Download as CSV")).toBeNull()
  })
})
