// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"

const getMyLeave = vi.fn(), requestLeave = vi.fn(), withdrawLeave = vi.fn()
vi.mock("../../api/payrollBureauPortal.api", () => ({ payrollBureauPortalApi: {
  getMyLeave: (...a: unknown[]) => getMyLeave(...a), requestLeave: (...a: unknown[]) => requestLeave(...a), withdrawLeave: (...a: unknown[]) => withdrawLeave(...a),
} }))
import { PortalLeave } from "./PortalLeave"
import type { ClientLeave, LeaveRequest } from "../../types/payLeave.types"

const request = (o: Partial<LeaveRequest> = {}): LeaveRequest => ({
  id: "r1", clientId: "cl1", clientName: "Acme", employeeId: "e1", employeeName: "Thandi Nkosi", leaveTypeId: "t1", leaveTypeName: "Annual leave",
  startDate: "2026-12-07", endDate: "2026-12-11", days: 5, status: "REQUESTED", source: "PORTAL", note: null, overBalance: false,
  requestedByName: "Client", requestedAt: "2026-11-27T08:00:00Z", ...o,
})
const data = (requests: LeaveRequest[] = []): ClientLeave => ({
  employees: [{ id: "e1", name: "Thandi Nkosi" }],
  types: [{ id: "t1", code: "ANNUAL", name: "Annual leave", daysPerYear: 15, paid: true }],
  balances: [{ employeeId: "e1", employeeName: "Thandi Nkosi", leaveTypeId: "t1", leaveTypeName: "Annual leave", accrued: 7.5, adjustments: 0, taken: 2, pending: 0, balance: 5.5 }],
  requests,
})

beforeEach(() => { [getMyLeave, requestLeave, withdrawLeave].forEach(f => f.mockReset()); getMyLeave.mockResolvedValue(data()) })
afterEach(cleanup)

describe("PortalLeave", () => {
  it("shows balances and says when there are no requests", async () => {
    render(<PortalLeave clientId="cl1" />)
    expect(await screen.findByText("5.5")).toBeTruthy()
    expect(screen.getByText("No leave requests yet.")).toBeTruthy()
  })
  it("keeps the send button off until the form is complete, then sends", async () => {
    requestLeave.mockResolvedValue(request())
    render(<PortalLeave clientId="cl1" />)
    const send = (await screen.findByRole("button", { name: "Send request" })) as HTMLButtonElement
    expect(send.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Employee"), { target: { value: "e1" } })
    fireEvent.change(screen.getByLabelText("Kind of leave"), { target: { value: "t1" } })
    fireEvent.change(screen.getByLabelText("First day"), { target: { value: "2026-12-07" } })
    fireEvent.change(screen.getByLabelText("Last day"), { target: { value: "2026-12-11" } })
    expect(send.disabled).toBe(false)
    fireEvent.click(send)
    await waitFor(() => expect(requestLeave).toHaveBeenCalledWith("cl1", { employeeId: "e1", leaveTypeId: "t1", startDate: "2026-12-07", endDate: "2026-12-11", note: undefined, }))
  })
  it("shows the server's message when the request is refused", async () => {
    requestLeave.mockRejectedValue({ response: { data: { message: "Thandi Nkosi already has leave from 2026-12-07 to 2026-12-11." } } })
    render(<PortalLeave clientId="cl1" />)
    fireEvent.change(await screen.findByLabelText("Employee"), { target: { value: "e1" } })
    fireEvent.change(screen.getByLabelText("Kind of leave"), { target: { value: "t1" } })
    fireEvent.change(screen.getByLabelText("First day"), { target: { value: "2026-12-07" } })
    fireEvent.change(screen.getByLabelText("Last day"), { target: { value: "2026-12-11" } })
    fireEvent.click(screen.getByRole("button", { name: "Send request" }))
    expect((await screen.findByRole("alert")).textContent).toContain("already has leave")
  })
  it("lets the client withdraw a waiting request but not a decided one", async () => {
    getMyLeave.mockResolvedValue(data([request(), request({ id: "r2", status: "APPROVED" })]))
    withdrawLeave.mockResolvedValue(request({ status: "CANCELLED" }))
    render(<PortalLeave clientId="cl1" />)
    const buttons = await screen.findAllByRole("button", { name: "Withdraw" })
    expect(buttons).toHaveLength(1)
    fireEvent.click(buttons[0])
    await waitFor(() => expect(withdrawLeave).toHaveBeenCalledWith("cl1", "r1"))
  })
  it("shows an error when leave cannot be loaded", async () => {
    getMyLeave.mockRejectedValue({ response: { data: { message: "You don't have access to this client" } } })
    render(<PortalLeave clientId="cl1" />)
    expect(await screen.findByText("You don't have access to this client")).toBeTruthy()
  })
})
