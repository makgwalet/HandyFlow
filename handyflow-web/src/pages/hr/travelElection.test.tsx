import { afterEach, describe, expect, it, vi, beforeEach } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import TravelElectionPanel from "./TravelElectionPanel"
import { canSetTravelShare, travelShareBody, travelShareProblem } from "./travelElection.logic"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), put: vi.fn() } }))

const view = { people: [{ employeeId: "e1", employeeName: "Thandi Zulu", travelAllowance: 3000, taxablePercent: 55 }] }

function wrap(perms: string[]) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><TravelElectionPanel permissions={perms} /></QueryClientProvider>)
}

afterEach(() => cleanup())
beforeEach(() => {
  vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.put).mockReset()
  vi.mocked(apiClient.get).mockImplementation(async (url: string) =>
    url.includes("travel-election") ? { data: { data: view } } : { data: { data: [{ id: "e1", fullName: "Thandi Zulu" }, { id: "e2", fullName: "Sipho Dlamini" }] } })
  vi.mocked(apiClient.put).mockResolvedValue({ data: { data: view } })
})

describe("travel election logic", () => {
  it("accepts blank and sensible percentages, refuses the rest, and needs a reason", () => {
    expect(travelShareProblem("", "no longer applies")).toBeNull()
    expect(travelShareProblem("55", "business use agreed")).toBeNull()
    expect(travelShareProblem("100", "business use agreed")).toBeNull()
    expect(travelShareProblem("0", "business use agreed")).not.toBeNull()
    expect(travelShareProblem("-5", "business use agreed")).not.toBeNull()
    expect(travelShareProblem("101", "business use agreed")).not.toBeNull()
    expect(travelShareProblem("abc", "business use agreed")).not.toBeNull()
    expect(travelShareProblem("55.555", "business use agreed")).not.toBeNull()
    expect(travelShareProblem("55", "  ab ")).not.toBeNull()
  })
  it("sends a blank as null and trims the reason", () => {
    expect(travelShareBody("", " why not ")).toEqual({ taxablePercent: null, reason: "why not" })
    expect(travelShareBody(" 55.5 ", "x reason")).toEqual({ taxablePercent: 55.5, reason: "x reason" })
  })
  it("only payroll configuration administrators may change it", () => {
    expect(canSetTravelShare(["PAYROLL_CONFIGURATION_ADMIN"])).toBe(true)
    expect(canSetTravelShare(["HR_MANAGE"])).toBe(false)
  })
})

describe("travel election panel", () => {
  it("lists people with their own share and suggests no percentage", async () => {
    wrap(["PAYROLL_CONFIGURATION_ADMIN"])
    expect(await screen.findByText("55%")).toBeTruthy()
    expect((screen.getByLabelText("Taxable share (%)") as HTMLInputElement).value).toBe("")
  })
  it("saves a share for the chosen person with a reason", async () => {
    wrap(["PAYROLL_CONFIGURATION_ADMIN"])
    await screen.findByText("55%")
    await waitFor(() => expect(screen.getByRole("option", { name: "Sipho Dlamini" })).toBeTruthy())
    fireEvent.change(screen.getByLabelText("Employee"), { target: { value: "e2" } })
    fireEvent.change(screen.getByLabelText("Taxable share (%)"), { target: { value: "40" } })
    fireEvent.change(screen.getByLabelText("Reason for the change"), { target: { value: "agreed with employee" } })
    fireEvent.click(screen.getByLabelText("Save travel allowance share"))
    await waitFor(() => expect(apiClient.put).toHaveBeenCalledWith("/api/v1/hr/travel-election/employees/e2", { taxablePercent: 40, reason: "agreed with employee" }))
  })
  it("cannot save without choosing a person or giving a reason", async () => {
    wrap(["PAYROLL_CONFIGURATION_ADMIN"])
    await screen.findByText("55%")
    expect((screen.getByLabelText("Save travel allowance share") as HTMLButtonElement).disabled).toBe(true)
  })
  it("shows no editing to someone without the right", async () => {
    wrap(["PAYROLL_READ"])
    await screen.findByText("55%")
    expect(screen.queryByLabelText("Save travel allowance share")).toBeNull()
    expect(screen.getByText(/Only a payroll configuration administrator/)).toBeTruthy()
  })
  it("shows nothing when the list cannot be read", async () => {
    vi.mocked(apiClient.get).mockRejectedValue(new Error("403"))
    wrap([])
    await waitFor(() => expect(apiClient.get).toHaveBeenCalled())
    expect(screen.queryByLabelText("Travel allowance share")).toBeNull()
  })
})
