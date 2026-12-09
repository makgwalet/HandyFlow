// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import CaseRulesTab from "./CaseRulesTab"

const api = vi.hoisted(() => ({ get: vi.fn(), put: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const perms = vi.hoisted(() => ({ admin: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perms.admin, usePermissions: () => perms.admin }))
function mount(on: boolean, admin = true, approval = false) {
  perms.admin = admin
  api.get.mockResolvedValue({ data: { data: { controlledTransitions: on, requireWriteOffApproval: approval } } }); api.put.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><CaseRulesTab /></QueryClientProvider>)
}
describe("CaseRulesTab", () => {
  beforeEach(() => { api.get.mockReset(); api.put.mockReset() })
  afterEach(() => cleanup())
  it("is off by default and says what off means", async () => {
    mount(false)
    expect(await screen.findByText(/Off: staff can move a case to any status except Closed/)).toBeTruthy()
    expect((screen.getByLabelText("Control manual status changes") as HTMLInputElement).checked).toBe(false)
  })
  it("switches on", async () => {
    mount(false)
    const box = await screen.findByLabelText("Control manual status changes")
    await waitFor(() => expect((box as HTMLInputElement).disabled).toBe(false))
    fireEvent.click(box)
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/debtcollection/case-controls", { controlledTransitions: true, requireWriteOffApproval: false }))
  })
  it("switches on two-person write-offs without touching the other setting", async () => {
    mount(true)
    const box = await screen.findByLabelText("Write-offs need a second supervisor")
    await waitFor(() => expect((box as HTMLInputElement).disabled).toBe(false))
    fireEvent.click(box)
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/debtcollection/case-controls", { controlledTransitions: true, requireWriteOffApproval: true }))
  })
  it("cannot be changed without admin rights", async () => {
    mount(true, false)
    expect(await screen.findByText(/Only a supervisor/)).toBeTruthy()
    expect((screen.getByLabelText("Control manual status changes") as HTMLInputElement).disabled).toBe(true)
  })
})
