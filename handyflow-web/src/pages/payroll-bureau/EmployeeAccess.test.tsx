// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"

const api = { getClients: vi.fn(), getSelfService: vi.fn(), getCertificateReleases: vi.fn(), inviteEmployee: vi.fn(), revokeEmployeeAccess: vi.fn(), releaseCertificates: vi.fn(), unreleaseCertificates: vi.fn() }
vi.mock("../../api/payrollBureau.api", () => ({ payrollBureauApi: new Proxy({}, { get: (_t, k: string) => (...a: unknown[]) => (api as Record<string, (...x: unknown[]) => unknown>)[k](...a) }) }))
import { BureauEmployeeAccessPage } from "./EmployeeAccess"
import type { AccessRow } from "../../types/payEmployeeAccess.types"

const row = (o: Partial<AccessRow> = {}): AccessRow => ({ employeeId: "e1", employeeName: "Thandi Nkosi", hasIdNumber: true, email: "t@x.co.za", status: "NONE", ...o })

async function open() {
  render(<BureauEmployeeAccessPage />)
  await screen.findByRole("option", { name: "Acme" })
  fireEvent.change(screen.getByLabelText("Client"), { target: { value: "c1" } })
}

beforeEach(() => {
  Object.values(api).forEach(f => f.mockReset())
  api.getClients.mockResolvedValue({ content: [{ id: "c1", tradingName: "Acme" }] })
  api.getSelfService.mockResolvedValue([row()])
  api.getCertificateReleases.mockResolvedValue([])
})
afterEach(cleanup)

describe("BureauEmployeeAccessPage", () => {
  it("invites an employee", async () => {
    api.inviteEmployee.mockResolvedValue(row({ status: "INVITED" }))
    await open()
    fireEvent.click(await screen.findByRole("button", { name: "Invite" }))
    await waitFor(() => expect(api.inviteEmployee).toHaveBeenCalledWith("c1", "e1"))
    expect((await screen.findByRole("status")).textContent).toContain("t@x.co.za")
  })
  it("says what is missing instead of offering an invite", async () => {
    api.getSelfService.mockResolvedValue([row({ email: null })])
    await open()
    expect(await screen.findByText(/Add an email address/)).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Invite" })).toBeNull()
  })
  it("switches access off after confirming", async () => {
    api.getSelfService.mockResolvedValue([row({ status: "ACTIVE", accessId: "a1" })])
    api.revokeEmployeeAccess.mockResolvedValue(null)
    vi.spyOn(window, "confirm").mockReturnValue(true)
    await open()
    fireEvent.click(await screen.findByRole("button", { name: "Switch off" }))
    await waitFor(() => expect(api.revokeEmployeeAccess).toHaveBeenCalledWith("c1", "a1"))
  })
  it("does nothing when the switch-off is not confirmed", async () => {
    api.getSelfService.mockResolvedValue([row({ status: "ACTIVE", accessId: "a1" })])
    vi.spyOn(window, "confirm").mockReturnValue(false)
    await open()
    fireEvent.click(await screen.findByRole("button", { name: "Switch off" }))
    expect(api.revokeEmployeeAccess).not.toHaveBeenCalled()
  })
  it("makes a period's certificate copies available and can hide them again", async () => {
    api.releaseCertificates.mockResolvedValue({})
    api.getCertificateReleases.mockResolvedValue([{ period: "ANNUAL", taxYear: 2026, releasedAt: "2026-11-27T08:00:00Z", releasedByName: "Sam" }])
    api.unreleaseCertificates.mockResolvedValue(null)
    await open()
    await screen.findByText("Annual 2025/2026")
    fireEvent.change(screen.getByLabelText("Tax year"), { target: { value: "2026" } })
    fireEvent.click(screen.getByRole("button", { name: "Make available" }))
    await waitFor(() => expect(api.releaseCertificates).toHaveBeenCalledWith("c1", { period: "ANNUAL", taxYear: 2026 }))
    fireEvent.click(await screen.findByRole("button", { name: "Hide" }))
    await waitFor(() => expect(api.unreleaseCertificates).toHaveBeenCalledWith("c1", "ANNUAL", 2026))
  })
})
