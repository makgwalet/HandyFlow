import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import CostingPanel from "./CostingPanel"
import { assignBody, assignProblem, canSetUpCosting, costCentreProblem, payGroupProblem, usableGroups, type CostingView } from "./costing.logic"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }))

const view: CostingView = {
  costCentres: [{ id: "c1", code: "OPS", name: "Operations", active: true }, { id: "c2", code: "OLD", name: "Old", active: false }],
  payGroups: [{ id: "g1", name: "Depot", active: true }],
  people: [{ employeeId: "e1", employeeName: "Thandi Zulu", costCentreId: "c1", costCentre: "OPS", payGroupId: "g1", payGroup: "Depot" }],
}
const wrap = (perms: string[]) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><CostingPanel permissions={perms} /></QueryClientProvider>)

afterEach(() => cleanup())
beforeEach(() => {
  vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.post).mockReset(); vi.mocked(apiClient.put).mockReset()
  vi.mocked(apiClient.get).mockImplementation(async (url: string) => url.includes("costing") ? { data: { data: view } } : { data: { data: [{ id: "e1", fullName: "Thandi Zulu" }] } })
  vi.mocked(apiClient.post).mockResolvedValue({ data: { data: view } }); vi.mocked(apiClient.put).mockResolvedValue({ data: { data: view } })
})

describe("costing logic", () => {
  it("checks codes, names, reasons", () => {
    expect(costCentreProblem("OPS-1", "Operations")).toBeNull()
    expect(costCentreProblem("", "x")).not.toBeNull(); expect(costCentreProblem("A".repeat(21), "x")).not.toBeNull()
    expect(costCentreProblem("OPS 1", "x")).not.toBeNull(); expect(costCentreProblem("OPS", " ")).not.toBeNull()
    expect(payGroupProblem("Depot")).toBeNull(); expect(payGroupProblem(" ")).not.toBeNull(); expect(payGroupProblem("n".repeat(101))).not.toBeNull()
    expect(assignProblem("", "moved to depot")).not.toBeNull(); expect(assignProblem("e1", "no")).not.toBeNull(); expect(assignProblem("e1", "moved to depot")).toBeNull()
  })
  it("sends blanks as nulls, offers only groups in use, and needs the configure right", () => {
    expect(assignBody("", "", " moved ")).toEqual({ costCentreId: null, payGroupId: null, reason: "moved" })
    expect(assignBody("c1", "g1", "moved")).toEqual({ costCentreId: "c1", payGroupId: "g1", reason: "moved" })
    expect(usableGroups(view).map(g => g.name)).toEqual(["Depot"]); expect(usableGroups(null)).toEqual([])
    expect(usableGroups({ ...view, payGroups: [{ id: "g", name: "Off", active: false }] })).toEqual([])
    expect(canSetUpCosting(["PAYROLL_CONFIGURATION_ADMIN"])).toBe(true); expect(canSetUpCosting(["PAYROLL_PREPARE"])).toBe(false)
  })
})

describe("costing panel", () => {
  it("lists what is set up and says nothing applies until it is", async () => {
    wrap(["PAYROLL_CONFIGURATION_ADMIN"])
    expect(await screen.findByLabelText("Switch off OPS")).toBeTruthy()
    expect(screen.getByText(/treated as before/)).toBeTruthy()
    expect(screen.getAllByText("Depot").length).toBeGreaterThan(0)
  })
  it("adds a cost centre only with a valid code and name", async () => {
    wrap(["PAYROLL_CONFIGURATION_ADMIN"])
    await screen.findByLabelText("Switch off OPS")
    expect((screen.getByLabelText("Add cost centre") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Cost centre code"), { target: { value: "HO" } })
    fireEvent.change(screen.getByLabelText("Cost centre name"), { target: { value: "Head office" } })
    fireEvent.click(screen.getByLabelText("Add cost centre"))
    await waitFor(() => expect(apiClient.post).toHaveBeenCalledWith("/api/v1/hr/costing/cost-centres", { code: "HO", name: "Head office" }))
  })
  it("moves a person with a reason and offers only centres in use", async () => {
    wrap(["PAYROLL_CONFIGURATION_ADMIN"])
    await screen.findByLabelText("Switch off OPS")
    await waitFor(() => expect(screen.getByRole("option", { name: "Thandi Zulu" })).toBeTruthy())
    expect(screen.queryByRole("option", { name: /OLD/ })).toBeNull()
    fireEvent.change(screen.getByLabelText("Employee"), { target: { value: "e1" } })
    fireEvent.change(screen.getByLabelText("Cost centre"), { target: { value: "c1" } })
    expect((screen.getByLabelText("Save assignment") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "moved to the depot" } })
    fireEvent.click(screen.getByLabelText("Save assignment"))
    await waitFor(() => expect(apiClient.put).toHaveBeenCalledWith("/api/v1/hr/costing/employees/e1", { costCentreId: "c1", payGroupId: null, reason: "moved to the depot" }))
  })
  it("switches one off instead of deleting", async () => {
    wrap(["PAYROLL_CONFIGURATION_ADMIN"])
    fireEvent.click(await screen.findByLabelText("Switch off OPS"))
    await waitFor(() => expect(apiClient.put).toHaveBeenCalledWith("/api/v1/hr/costing/cost-centres/c1/active", { active: false }))
  })
  it("is read-only without the right, and hidden when it cannot be read", async () => {
    wrap(["PAYROLL_READ"])
    await screen.findByText(/treated as before/)
    expect(screen.queryByLabelText("Add cost centre")).toBeNull(); expect(screen.getByText(/Only someone who configures payroll/)).toBeTruthy()
    cleanup()
    vi.mocked(apiClient.get).mockRejectedValue(new Error("403"))
    wrap([])
    await waitFor(() => expect(apiClient.get).toHaveBeenCalled())
    expect(screen.queryByLabelText("Cost centres and pay groups")).toBeNull()
  })
})
