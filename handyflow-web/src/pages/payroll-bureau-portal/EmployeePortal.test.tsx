// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"

const api = {
  getMyAccesses: vi.fn(), getMyPayslips: vi.fn(), downloadMyPayslip: vi.fn(), getMyCertificates: vi.fn(), downloadMyCertificate: vi.fn(),
  getMyOwnLeave: vi.fn(), askMyLeave: vi.fn(), withdrawMyLeave: vi.fn(), getMyBank: vi.fn(), askMyBankChange: vi.fn(),
}
vi.mock("../../api/payrollBureauPortal.api", () => ({ payrollBureauPortalApi: new Proxy({}, { get: (_t, k: string) => (...a: unknown[]) => (api as Record<string, (...x: unknown[]) => unknown>)[k](...a) }) }))
import { EmployeePortal } from "./EmployeePortal"
import type { ClientLeave } from "../../types/payLeave.types"

const leave: ClientLeave = {
  employees: [{ id: "e1", name: "Thandi Nkosi" }],
  types: [{ id: "t1", code: "ANNUAL", name: "Annual leave", daysPerYear: 15, paid: true }],
  balances: [{ employeeId: "e1", employeeName: "Thandi Nkosi", leaveTypeId: "t1", leaveTypeName: "Annual leave", accrued: 7.5, adjustments: 0, taken: 2, pending: 0, balance: 5.5 }],
  requests: [{ id: "r1", clientId: "c1", clientName: "Acme", employeeId: "e1", employeeName: "Thandi Nkosi", leaveTypeId: "t1", leaveTypeName: "Annual leave", startDate: "2026-12-07", endDate: "2026-12-11", days: 5, status: "REQUESTED", source: "EMPLOYEE", overBalance: false, requestedAt: "2026-11-27T08:00:00Z" }],
}

beforeEach(() => {
  Object.values(api).forEach(f => f.mockReset())
  api.getMyAccesses.mockResolvedValue([{ accessId: "a1", employeeName: "Thandi Nkosi", employerName: "Acme" }])
  api.getMyPayslips.mockResolvedValue([{ payslipId: "p1", runId: "r1", runNumber: "PR-1", periodStart: "2026-10-01", periodEnd: "2026-10-31", payDate: "2026-10-31", earnings: 20000, deductions: 4000, net: 16000 }])
  api.getMyCertificates.mockResolvedValue([])
  api.getMyOwnLeave.mockResolvedValue(leave)
  api.getMyBank.mockResolvedValue({ bankName: "FNB", accountMasked: "****4567", branchCode: "250655", changePending: false })
  Object.assign(window.URL, { createObjectURL: vi.fn(() => "blob:x"), revokeObjectURL: vi.fn() })
})
afterEach(cleanup)

describe("EmployeePortal", () => {
  it("says so when the person has no employee access", async () => {
    api.getMyAccesses.mockResolvedValue([])
    render(<EmployeePortal />)
    expect(await screen.findByText(/don't have employee access/i)).toBeTruthy()
  })
  it("lists payslips and downloads one", async () => {
    api.downloadMyPayslip.mockResolvedValue(new Blob(["pdf"]))
    render(<EmployeePortal />)
    expect(await screen.findByText(/R 16,000|R 16 000|R 16\s?000/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Download" }))
    await waitFor(() => expect(api.downloadMyPayslip).toHaveBeenCalledWith("a1", "p1"))
  })
  it("says when no certificates are available yet", async () => {
    render(<EmployeePortal />)
    await screen.findByText("Download")
    fireEvent.click(screen.getByRole("button", { name: "Tax certificates" }))
    expect(await screen.findByText(/has not made any tax certificates available/i)).toBeTruthy()
  })
  it("shows leave balances and withdraws a waiting request", async () => {
    api.withdrawMyLeave.mockResolvedValue({})
    render(<EmployeePortal />)
    await screen.findByText("Download")
    fireEvent.click(screen.getByRole("button", { name: "Leave" }))
    expect(await screen.findByText("5.5")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Withdraw" }))
    await waitFor(() => expect(api.withdrawMyLeave).toHaveBeenCalledWith("a1", "r1"))
  })
  it("asks for leave only when the form is complete", async () => {
    api.askMyLeave.mockResolvedValue({})
    render(<EmployeePortal />)
    await screen.findByText("Download")
    fireEvent.click(screen.getByRole("button", { name: "Leave" }))
    await screen.findByText("5.5")
    fireEvent.click(screen.getByRole("button", { name: "Send request" }))
    expect(screen.getByRole("alert").textContent).toContain("kind of leave")
    expect(api.askMyLeave).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText("Kind of leave"), { target: { value: "t1" } })
    fireEvent.change(screen.getByLabelText("First day"), { target: { value: "2026-12-14" } })
    fireEvent.change(screen.getByLabelText("Last day"), { target: { value: "2026-12-15" } })
    fireEvent.click(screen.getByRole("button", { name: "Send request" }))
    await waitFor(() => expect(api.askMyLeave).toHaveBeenCalledWith("a1", { leaveTypeId: "t1", startDate: "2026-12-14", endDate: "2026-12-15", note: undefined }))
  })
  it("shows masked bank details and checks a change before sending it", async () => {
    api.askMyBankChange.mockResolvedValue({ bankName: "FNB", accountMasked: "****4567", branchCode: "250655", changePending: true })
    render(<EmployeePortal />)
    await screen.findByText("Download")
    fireEvent.click(screen.getByRole("button", { name: "Bank details" }))
    expect(await screen.findByText(/\*\*\*\*4567/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Bank name"), { target: { value: "Nedbank" } })
    fireEvent.change(screen.getByLabelText("Account number"), { target: { value: "12ab" } })
    fireEvent.change(screen.getByLabelText("Branch code"), { target: { value: "198765" } })
    fireEvent.click(screen.getByRole("button", { name: "Send for checking" }))
    expect(screen.getByRole("alert").textContent).toContain("account number")
    expect(api.askMyBankChange).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText("Account number"), { target: { value: "1234567890" } })
    fireEvent.click(screen.getByRole("button", { name: "Send for checking" }))
    await waitFor(() => expect(api.askMyBankChange).toHaveBeenCalledWith("a1", { bankName: "Nedbank", accountNumber: "1234567890", branchCode: "198765" }))
  })
  it("shows a waiting bank change instead of the form", async () => {
    api.getMyBank.mockResolvedValue({ bankName: "FNB", accountMasked: "****4567", branchCode: "250655", changePending: true, changeRequestedAt: "2026-11-27T08:00:00Z" })
    render(<EmployeePortal />)
    await screen.findByText("Download")
    fireEvent.click(screen.getByRole("button", { name: "Bank details" }))
    expect(await screen.findByText(/waiting to be checked/i)).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Send for checking" })).toBeNull()
  })
})
