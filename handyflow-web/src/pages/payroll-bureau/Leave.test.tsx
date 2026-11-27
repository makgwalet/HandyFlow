// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup, within } from "@testing-library/react"

const getLeaveRequests = vi.fn(), getClients = vi.fn(), getClientLeave = vi.fn(), approveLeave = vi.fn(), rejectLeave = vi.fn()
const cancelLeave = vi.fn(), createLeaveRequest = vi.fn(), adjustLeave = vi.fn(), saveLeaveType = vi.fn()
vi.mock("../../api/payrollBureau.api", () => ({
  payrollBureauApi: {
    getLeaveRequests: () => getLeaveRequests(), getClients: (...a: unknown[]) => getClients(...a), getClientLeave: (...a: unknown[]) => getClientLeave(...a),
    approveLeave: (...a: unknown[]) => approveLeave(...a), rejectLeave: (...a: unknown[]) => rejectLeave(...a), cancelLeave: (...a: unknown[]) => cancelLeave(...a),
    createLeaveRequest: (...a: unknown[]) => createLeaveRequest(...a), adjustLeave: (...a: unknown[]) => adjustLeave(...a), saveLeaveType: (...a: unknown[]) => saveLeaveType(...a),
  },
}))
import { BureauLeavePage } from "./Leave"
import { filterLeave, leaveFormProblem, adjustProblem, fmtDays } from "./leaveHelpers"
import type { LeaveRequest, ClientLeave } from "../../types/payLeave.types"

const req = (o: Partial<LeaveRequest> = {}): LeaveRequest => ({
  id: "r1", clientId: "c1", clientName: "Acme", employeeId: "e1", employeeName: "Thandi Nkosi", leaveTypeId: "t1", leaveTypeName: "Annual leave",
  startDate: "2026-12-07", endDate: "2026-12-11", days: 5, status: "REQUESTED", source: "PORTAL", note: null, overBalance: false,
  requestedByName: null, requestedAt: "2026-11-27T08:00:00Z", ...o,
})
const clientLeave: ClientLeave = {
  employees: [{ id: "e1", name: "Thandi Nkosi" }],
  types: [{ id: "t1", code: "ANNUAL", name: "Annual leave", daysPerYear: 15, paid: true }],
  balances: [{ employeeId: "e1", employeeName: "Thandi Nkosi", leaveTypeId: "t1", leaveTypeName: "Annual leave", accrued: 7.5, adjustments: 0, taken: 2, pending: 5, balance: 5.5 }],
  requests: [],
}

beforeEach(() => {
  [getLeaveRequests, getClients, getClientLeave, approveLeave, rejectLeave, cancelLeave, createLeaveRequest, adjustLeave, saveLeaveType].forEach(f => f.mockReset())
  getClients.mockResolvedValue({ content: [{ id: "c1", tradingName: "Acme" }] })
  getClientLeave.mockResolvedValue(clientLeave)
})
afterEach(() => { cleanup(); vi.restoreAllMocks() })

describe("leave helpers", () => {
  it("filters to waiting by default", () => {
    const items = [req(), req({ id: "r2", status: "APPROVED" })]
    expect(filterLeave(items, "waiting")).toHaveLength(1)
    expect(filterLeave(items, "all")).toHaveLength(2)
  })
  it("checks the form", () => {
    expect(leaveFormProblem({ employeeId: "", leaveTypeId: "t", startDate: "a", endDate: "b" })).toMatch(/employee/i)
    expect(leaveFormProblem({ employeeId: "e", leaveTypeId: "t", startDate: "2026-12-10", endDate: "2026-12-09" })).toMatch(/before/i)
    expect(leaveFormProblem({ employeeId: "e", leaveTypeId: "t", startDate: "2026-12-09", endDate: "2026-12-10" })).toBeNull()
  })
  it("checks the adjustment", () => {
    expect(adjustProblem({ employeeId: "e", leaveTypeId: "t", days: "0", reason: "opening balance" })).toBeTruthy()
    expect(adjustProblem({ employeeId: "e", leaveTypeId: "t", days: "5", reason: "no" })).toBeTruthy()
    expect(adjustProblem({ employeeId: "e", leaveTypeId: "t", days: "-2", reason: "opening balance" })).toBeNull()
  })
  it("formats days", () => { expect(fmtDays(1)).toBe("1 day"); expect(fmtDays(5)).toBe("5 days"); expect(fmtDays(7.5)).toBe("7.5 days") })
})

describe("BureauLeavePage", () => {
  it("shows waiting requests and approves one", async () => {
    getLeaveRequests.mockResolvedValue([req(), req({ id: "r2", status: "APPROVED", employeeName: "Sipho Dlamini" })])
    approveLeave.mockResolvedValue(req({ status: "APPROVED" }))
    render(<BureauLeavePage />)
    expect(await screen.findByText("Thandi Nkosi")).toBeTruthy()
    expect(screen.queryByText("Sipho Dlamini")).toBeNull()
    fireEvent.click(screen.getByRole("button", { name: "Approve" }))
    await waitFor(() => expect(approveLeave).toHaveBeenCalledWith("r1", undefined))
  })
  it("asks why when the request is more than the balance", async () => {
    getLeaveRequests.mockResolvedValue([req({ overBalance: true })])
    approveLeave.mockResolvedValue(req({ status: "APPROVED" }))
    vi.spyOn(window, "prompt").mockReturnValue("Unpaid shortfall agreed")
    render(<BureauLeavePage />)
    expect(await screen.findByText("More than the balance")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Approve" }))
    await waitFor(() => expect(approveLeave).toHaveBeenCalledWith("r1", "Unpaid shortfall agreed"))
  })
  it("does not approve an over-balance request without a reason", async () => {
    getLeaveRequests.mockResolvedValue([req({ overBalance: true })])
    vi.spyOn(window, "prompt").mockReturnValue(null)
    render(<BureauLeavePage />)
    fireEvent.click(await screen.findByRole("button", { name: "Approve" }))
    expect(approveLeave).not.toHaveBeenCalled()
  })
  it("rejects with a reason", async () => {
    getLeaveRequests.mockResolvedValue([req()])
    rejectLeave.mockResolvedValue(req({ status: "REJECTED" }))
    vi.spyOn(window, "prompt").mockReturnValue("Busy period")
    render(<BureauLeavePage />)
    fireEvent.click(await screen.findByRole("button", { name: "Reject" }))
    await waitFor(() => expect(rejectLeave).toHaveBeenCalledWith("r1", "Busy period"))
  })
  it("shows the server's message when approval fails", async () => {
    getLeaveRequests.mockResolvedValue([req()])
    approveLeave.mockRejectedValue({ response: { data: { message: "This request has already been decided." } } })
    render(<BureauLeavePage />)
    fireEvent.click(await screen.findByRole("button", { name: "Approve" }))
    const alert = await screen.findByRole("alert")
    expect(alert.textContent).toContain("already been decided")
  })
  it("shows balances for a chosen client", async () => {
    getLeaveRequests.mockResolvedValue([])
    render(<BureauLeavePage />)
    expect(await screen.findByText("No leave requests to show.")).toBeTruthy()
    const select = await screen.findByLabelText("Client")
    await waitFor(() => expect(within(select).getAllByRole("option").length).toBeGreaterThan(1))
    fireEvent.change(select, { target: { value: "c1" } })
    expect(await screen.findByText("5.5")).toBeTruthy()
    expect(screen.getByText(/Annual leave 15 a year/)).toBeTruthy()
  })
  it("enters leave for an employee", async () => {
    getLeaveRequests.mockResolvedValue([])
    createLeaveRequest.mockResolvedValue(req())
    render(<BureauLeavePage />)
    const select = await screen.findByLabelText("Client")
    await waitFor(() => expect(within(select).getAllByRole("option").length).toBeGreaterThan(1))
    fireEvent.change(select, { target: { value: "c1" } })
    fireEvent.click(await screen.findByRole("button", { name: "Enter leave" }))
    fireEvent.change(await screen.findByLabelText("Employee"), { target: { value: "e1" } })
    fireEvent.change(screen.getByLabelText("Kind of leave"), { target: { value: "t1" } })
    fireEvent.change(screen.getByLabelText("First day"), { target: { value: "2026-12-07" } })
    fireEvent.change(screen.getByLabelText("Last day"), { target: { value: "2026-12-11" } })
    const buttons = screen.getAllByRole("button", { name: "Enter leave" })
    fireEvent.click(buttons[buttons.length - 1])
    await waitFor(() => expect(createLeaveRequest).toHaveBeenCalledWith("c1", { employeeId: "e1", leaveTypeId: "t1", startDate: "2026-12-07", endDate: "2026-12-11", note: undefined }))
  })
})
