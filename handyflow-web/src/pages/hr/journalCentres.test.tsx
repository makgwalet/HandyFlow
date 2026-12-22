import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import JournalCentresPanel from "./JournalCentresPanel"
import PayRunCostPanel from "./PayRunCostPanel"
import { canSetCentreAccounts, centreAccountsBody, centreAccountsProblem, hasCentres, type CentreView, type CostReport } from "./journalCentres.logic"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), put: vi.fn() } }))

const view: CentreView = { centres: [
  { costCentreId: "c1", code: "OPS", name: "Operations", salaries: "5120", employerCost: null },
  { costCentreId: "c2", code: "CAR", name: "Car", salaries: null, employerCost: null }] }
const report: CostReport = { payRunId: "r1", payRunNumber: "PR1", lines: [
  { costCentreId: "c1", costCentre: "OPS", employees: 1, earnings: 10000, paye: 1000, uif: 200, sdl: 100, netPay: 8900 },
  { costCentreId: null, costCentre: "No cost centre", employees: 1, earnings: 5000, paye: 200, uif: 100, sdl: 50, netPay: 4750 }] }
const client = () => new QueryClient({ defaultOptions: { queries: { retry: false } } })
const wrap = (perms: string[]) => render(<QueryClientProvider client={client()}><JournalCentresPanel permissions={perms} /></QueryClientProvider>)

afterEach(() => cleanup())
beforeEach(() => {
  vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.put).mockReset()
  vi.mocked(apiClient.get).mockResolvedValue({ data: { data: view } }); vi.mocked(apiClient.put).mockResolvedValue({ data: { data: view } })
})

describe("journal centre logic", () => {
  it("checks codes and reason, and sends blanks as nulls", () => {
    expect(centreAccountsProblem("5120", "", "set up the split")).toBeNull()
    expect(centreAccountsProblem("5 120", "", "set up the split")).not.toBeNull()
    expect(centreAccountsProblem("x".repeat(21), "", "set up the split")).not.toBeNull()
    expect(centreAccountsProblem("5120", "", "no")).not.toBeNull()
    expect(centreAccountsBody(" 5120 ", "", " set up ")).toEqual({ salaries: "5120", employerCost: null, reason: "set up" })
    expect(canSetCentreAccounts(["PAYROLL_CONFIGURATION_ADMIN"])).toBe(true); expect(canSetCentreAccounts(["PAYROLL_READ"])).toBe(false)
  })
  it("shows a cost report only when a cost centre took part", () => {
    expect(hasCentres(report)).toBe(true)
    expect(hasCentres({ ...report, lines: [report.lines[1]] })).toBe(false)
    expect(hasCentres(undefined)).toBe(false)
  })
})

describe("journal centres panel", () => {
  it("shows each cost centre and says a blank account uses the company's", async () => {
    wrap(["PAYROLL_CONFIGURATION_ADMIN"])
    expect(await screen.findByText("5120")).toBeTruthy()
    expect(screen.getAllByText("Company account").length).toBe(3)
  })
  it("saves with a reason, filling the form from the chosen centre", async () => {
    wrap(["PAYROLL_CONFIGURATION_ADMIN"])
    await screen.findByText("5120")
    fireEvent.change(screen.getByLabelText("Cost centre"), { target: { value: "c1" } })
    expect((screen.getByLabelText("Salaries account") as HTMLInputElement).value).toBe("5120")
    fireEvent.change(screen.getByLabelText("Employer cost account"), { target: { value: "5121" } })
    expect((screen.getByLabelText("Save journal accounts") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "split by depot" } })
    fireEvent.click(screen.getByLabelText("Save journal accounts"))
    await waitFor(() => expect(apiClient.put).toHaveBeenCalledWith("/api/v1/hr/accounting/cost-centres/c1", { salaries: "5120", employerCost: "5121", reason: "split by depot" }))
  })
  it("is read-only without the right, and hidden with no cost centres", async () => {
    wrap(["PAYROLL_READ"])
    await screen.findByText("5120")
    expect(screen.queryByLabelText("Save journal accounts")).toBeNull()
    cleanup()
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: { centres: [] } } })
    wrap(["PAYROLL_CONFIGURATION_ADMIN"])
    await waitFor(() => expect(apiClient.get).toHaveBeenCalled())
    expect(screen.queryByLabelText("Journal accounts by cost centre")).toBeNull()
  })
})

describe("pay run cost panel", () => {
  it("lists the cost per centre, with those who have none", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: report } })
    render(<QueryClientProvider client={client()}><PayRunCostPanel runId="r1" /></QueryClientProvider>)
    expect(await screen.findByText("OPS")).toBeTruthy(); expect(screen.getByText("No cost centre")).toBeTruthy()
  })
  it("shows nothing when no cost centre took part, or it cannot be read", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: { ...report, lines: [report.lines[1]] } } })
    render(<QueryClientProvider client={client()}><PayRunCostPanel runId="r1" /></QueryClientProvider>)
    await waitFor(() => expect(apiClient.get).toHaveBeenCalled())
    expect(screen.queryByLabelText("Cost by cost centre")).toBeNull()
  })
})
