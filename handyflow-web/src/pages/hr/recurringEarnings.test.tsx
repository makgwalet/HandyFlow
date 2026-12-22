import { afterEach, describe, expect, it, vi, beforeEach } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import RecurringEarningsPanel from "./RecurringEarningsPanel"
import { allowanceBody, allowanceProblem, allowanceStatus, canEnterAllowances, emptyAllowance, reasonProblem, type Allowance } from "./recurringEarnings.logic"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn() } }))

const phone: Allowance = { id: "a1", employeeId: "e1", employeeName: "Thandi Zulu", description: "Cell phone allowance", amount: 350, startDate: "2027-04-01", endDate: null, basis: "Employment contract, clause 7", status: "ACTIVE" }
const good = { ...emptyAllowance(), employeeId: "e1", description: "Cell phone allowance", amount: "350", startDate: "2027-04-01", basis: "Employment contract, clause 7" }
const wrap = (perms: string[]) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><RecurringEarningsPanel permissions={perms} /></QueryClientProvider>)

afterEach(() => cleanup())
beforeEach(() => {
  vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.post).mockReset()
  vi.mocked(apiClient.get).mockImplementation(async (url: string) => url.includes("recurring-earnings") ? { data: { data: [phone] } } : { data: { data: [{ id: "e1", fullName: "Thandi Zulu" }] } })
  vi.mocked(apiClient.post).mockResolvedValue({ data: { data: phone } })
})

describe("allowance logic", () => {
  it("accepts a good allowance and refuses the gaps", () => {
    expect(allowanceProblem(good)).toBeNull()
    expect(allowanceProblem({ ...good, endDate: "2027-09-30" })).toBeNull()
    expect(allowanceProblem({ ...good, employeeId: "" })).not.toBeNull()
    expect(allowanceProblem({ ...good, description: " " })).not.toBeNull()
    expect(allowanceProblem({ ...good, amount: "0" })).not.toBeNull()
    expect(allowanceProblem({ ...good, amount: "350.123" })).not.toBeNull()
    expect(allowanceProblem({ ...good, startDate: "" })).not.toBeNull()
    expect(allowanceProblem({ ...good, endDate: "2027-03-31" })).toMatch(/end before/)
    expect(allowanceProblem({ ...good, basis: " ok " })).toMatch(/rests on/)
  })
  it("builds the request with a null for no end date", () => {
    expect(allowanceBody(good)).toEqual({ description: "Cell phone allowance", amount: 350, startDate: "2027-04-01", endDate: null, basis: "Employment contract, clause 7" })
  })
  it("needs a reason and names the state", () => {
    expect(reasonProblem("no")).not.toBeNull(); expect(reasonProblem("no longer applies")).toBeNull()
    expect(allowanceStatus(phone)).toBe("Active"); expect(allowanceStatus({ ...phone, status: "PAUSED" })).toBe("Paused"); expect(allowanceStatus({ ...phone, status: "CANCELLED" })).toBe("Cancelled")
    expect(canEnterAllowances(["PAYROLL_PREPARE"])).toBe(true); expect(canEnterAllowances(["PAYROLL_READ"])).toBe(false)
  })
})

describe("allowances panel", () => {
  it("lists them and says how they are taxed", async () => {
    wrap(["PAYROLL_PREPARE"])
    expect(await screen.findByText("Cell phone allowance")).toBeTruthy()
    expect(screen.getByText(/PAYE, UIF and SDL are worked on it like salary/)).toBeTruthy()
  })
  it("cannot be entered without saying what it rests on, then enters", async () => {
    wrap(["PAYROLL_PREPARE"])
    await screen.findByText("Cell phone allowance")
    await waitFor(() => expect(screen.getByRole("option", { name: "Thandi Zulu" })).toBeTruthy())
    fireEvent.change(screen.getByLabelText("Employee"), { target: { value: "e1" } })
    fireEvent.change(screen.getByLabelText("Description"), { target: { value: "Standby allowance" } })
    fireEvent.change(screen.getByLabelText("Paid each month"), { target: { value: "1200" } })
    fireEvent.change(screen.getByLabelText("Starts"), { target: { value: "2027-04-01" } })
    expect((screen.getByLabelText("Enter allowance") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("What it rests on"), { target: { value: "Letter of 1 March 2027" } })
    fireEvent.click(screen.getByLabelText("Enter allowance"))
    await waitFor(() => expect(apiClient.post).toHaveBeenCalledWith("/api/v1/hr/employees/e1/recurring-earnings", expect.objectContaining({ description: "Standby allowance", amount: 1200, endDate: null })))
  })
  it("cancels with a reason", async () => {
    wrap(["PAYROLL_PREPARE"])
    fireEvent.click(await screen.findByLabelText("Cancel Cell phone allowance"))
    expect((screen.getByLabelText("Confirm") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason to cancel"), { target: { value: "contract changed" } })
    fireEvent.click(screen.getByLabelText("Confirm"))
    await waitFor(() => expect(apiClient.post).toHaveBeenCalledWith("/api/v1/hr/recurring-earnings/a1/cancel", { reason: "contract changed" }))
  })
  it("gives no controls without the right, and nothing when it cannot be read", async () => {
    wrap(["PAYROLL_READ"])
    await screen.findByText("Cell phone allowance")
    expect(screen.queryByLabelText("Enter allowance")).toBeNull(); expect(screen.getByText(/Only someone who prepares payroll/)).toBeTruthy()
    cleanup()
    vi.mocked(apiClient.get).mockRejectedValue(new Error("403"))
    wrap([])
    await waitFor(() => expect(apiClient.get).toHaveBeenCalled())
    expect(screen.queryByLabelText("Recurring allowances")).toBeNull()
  })
})
