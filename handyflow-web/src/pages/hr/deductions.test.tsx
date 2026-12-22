import { afterEach, describe, expect, it, vi, beforeEach } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import DeductionsPanel from "./DeductionsPanel"
import { canEnterDeductions, deductionBody, deductionProblem, emptyForm, reasonProblem, statusText, type Deduction } from "./deductions.logic"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn() } }))

const loan: Deduction = { id: "d1", employeeId: "e1", employeeName: "Thandi Zulu", kind: "LOAN", kindLabel: "Loan repayment", description: "Staff loan", instalment: 500,
  totalOwed: 6000, taken: 1500, balance: 4500, startDate: "2027-03-01", priority: 10, consentRef: "Signed loan agreement", status: "ACTIVE", files: 1 }
const good = { ...emptyForm(), employeeId: "e1", description: "Staff loan", instalment: "500", total: "6000", startDate: "2027-03-01", consentRef: "Signed loan agreement" }

const wrap = (perms: string[]) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><DeductionsPanel permissions={perms} /></QueryClientProvider>)

afterEach(() => cleanup())
beforeEach(() => {
  vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.post).mockReset()
  vi.mocked(apiClient.get).mockImplementation(async (url: string) => url.includes("/deductions") ? { data: { data: [loan] } } : { data: { data: [{ id: "e1", fullName: "Thandi Zulu" }] } })
  vi.mocked(apiClient.post).mockResolvedValue({ data: { data: { ...loan, id: "d2" } } })
})

describe("deduction logic", () => {
  it("accepts a good loan and refuses the gaps", () => {
    expect(deductionProblem(good)).toBeNull()
    expect(deductionProblem({ ...good, employeeId: "" })).not.toBeNull()
    expect(deductionProblem({ ...good, total: "" })).toMatch(/total owed/)
    expect(deductionProblem({ ...good, kind: "UNION_DUES", total: "" })).toBeNull()
    expect(deductionProblem({ ...good, instalment: "0" })).not.toBeNull()
    expect(deductionProblem({ ...good, instalment: "7000" })).toMatch(/more than the total/)
    expect(deductionProblem({ ...good, instalment: "10.555" })).not.toBeNull()
    expect(deductionProblem({ ...good, startDate: "" })).not.toBeNull()
    expect(deductionProblem({ ...good, priority: "0" })).not.toBeNull()
    expect(deductionProblem({ ...good, priority: "1001" })).not.toBeNull()
    expect(deductionProblem({ ...good, priority: "5" })).toBeNull()
    expect(deductionProblem({ ...good, consentRef: " ok " })).toMatch(/consent/)
  })
  it("builds the request with nulls for blanks", () => {
    expect(deductionBody({ ...good, kind: "UNION_DUES", total: "" })).toEqual({ kind: "UNION_DUES", description: "Staff loan", instalment: 500, totalOwed: null, startDate: "2027-03-01", priority: null, consentRef: "Signed loan agreement" })
  })
  it("needs a reason, and says what state a deduction is in", () => {
    expect(reasonProblem("no")).not.toBeNull(); expect(reasonProblem("loan settled early")).toBeNull()
    expect(statusText(loan)).toBe("Active"); expect(statusText({ ...loan, status: "PAUSED" })).toBe("Paused"); expect(statusText({ ...loan, status: "CANCELLED" })).toBe("Cancelled")
    expect(statusText({ ...loan, balance: 0 })).toBe("Paid off")
    expect(statusText({ ...loan, kind: "UNION_DUES", totalOwed: null, balance: null })).toBe("Active")
  })
  it("only people who prepare payroll may enter", () => { expect(canEnterDeductions(["PAYROLL_PREPARE"])).toBe(true); expect(canEnterDeductions(["PAYROLL_APPROVE"])).toBe(false) })
})

describe("deductions panel", () => {
  it("lists what is owing and says what is taken", async () => {
    wrap(["PAYROLL_PREPARE"])
    expect(await screen.findByText("Loan repayment: Staff loan")).toBeTruthy()
    expect(screen.getByText("4 500,00", { exact: false })).toBeTruthy()
    expect(screen.getByText(/after tax, so PAYE, UIF and SDL do not change/)).toBeTruthy()
  })
  it("cannot be entered without the consent named", async () => {
    wrap(["PAYROLL_PREPARE"])
    await screen.findByText("Loan repayment: Staff loan")
    await waitFor(() => expect(screen.getByRole("option", { name: "Thandi Zulu" })).toBeTruthy())
    fireEvent.change(screen.getByLabelText("Employee"), { target: { value: "e1" } })
    fireEvent.change(screen.getByLabelText("Description"), { target: { value: "Staff loan" } })
    fireEvent.change(screen.getByLabelText("Taken each pay"), { target: { value: "500" } })
    fireEvent.change(screen.getByLabelText(/Total owed/), { target: { value: "6000" } })
    fireEvent.change(screen.getByLabelText("Starts"), { target: { value: "2027-03-01" } })
    expect((screen.getByLabelText("Enter deduction") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Consent or order it rests on"), { target: { value: "Signed loan agreement" } })
    expect((screen.getByLabelText("Enter deduction") as HTMLButtonElement).disabled).toBe(false)
  })
  it("enters a deduction", async () => {
    wrap(["PAYROLL_PREPARE"])
    await screen.findByText("Loan repayment: Staff loan")
    await waitFor(() => expect(screen.getByRole("option", { name: "Thandi Zulu" })).toBeTruthy())
    fireEvent.change(screen.getByLabelText("Employee"), { target: { value: "e1" } })
    fireEvent.change(screen.getByLabelText("Description"), { target: { value: "Staff loan" } })
    fireEvent.change(screen.getByLabelText("Taken each pay"), { target: { value: "500" } })
    fireEvent.change(screen.getByLabelText(/Total owed/), { target: { value: "6000" } })
    fireEvent.change(screen.getByLabelText("Starts"), { target: { value: "2027-03-01" } })
    fireEvent.change(screen.getByLabelText("Consent or order it rests on"), { target: { value: "Signed loan agreement" } })
    fireEvent.click(screen.getByLabelText("Enter deduction"))
    await waitFor(() => expect(apiClient.post).toHaveBeenCalledWith("/api/v1/hr/employees/e1/deductions", expect.objectContaining({ kind: "LOAN", instalment: 500, totalOwed: 6000, consentRef: "Signed loan agreement" })))
  })
  it("pauses with a reason", async () => {
    wrap(["PAYROLL_PREPARE"])
    fireEvent.click(await screen.findByLabelText("Pause Staff loan"))
    expect((screen.getByLabelText("Confirm") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason to pause"), { target: { value: "unpaid leave this month" } })
    fireEvent.click(screen.getByLabelText("Confirm"))
    await waitFor(() => expect(apiClient.post).toHaveBeenCalledWith("/api/v1/hr/deductions/d1/pause", { reason: "unpaid leave this month" }))
  })
  it("shows no entering or changing without the right", async () => {
    wrap(["PAYROLL_READ"])
    await screen.findByText("Loan repayment: Staff loan")
    expect(screen.queryByLabelText("Enter deduction")).toBeNull(); expect(screen.queryByLabelText("Pause Staff loan")).toBeNull()
    expect(screen.getByText(/Only someone who prepares payroll/)).toBeTruthy()
  })
  it("shows nothing when the list cannot be read", async () => {
    vi.mocked(apiClient.get).mockRejectedValue(new Error("403"))
    wrap([])
    await waitFor(() => expect(apiClient.get).toHaveBeenCalled())
    expect(screen.queryByLabelText("Agreed deductions")).toBeNull()
  })
})
