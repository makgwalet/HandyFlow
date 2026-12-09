// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import CollAgencyDisputesTab from "./CollAgencyDisputesTab"

const api = vi.hoisted(() => ({ get: vi.fn(), put: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const perms = vi.hoisted(() => ({ admin: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perms.admin, usePermissions: () => perms.admin }))

function mount(open: any[], hold: boolean, admin = true) {
  perms.admin = admin
  api.get.mockImplementation((url: string) => Promise.resolve({ data: url.endsWith("/dispute-settings") ? { holdEnforced: hold } : open }))
  api.put.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><CollAgencyDisputesTab /></QueryClientProvider>)
}
const d = { id: "d1", debtorAccountId: "a1", debtorName: "Ann Smith", accountReference: "R-1", raisedDate: "2026-12-01", raisedVia: "CLIENT", reason: "Wrong customer", status: "OPEN" }

describe("CollAgencyDisputesTab", () => {
  beforeEach(() => { api.get.mockReset(); api.put.mockReset() })
  afterEach(() => cleanup())

  it("lists open disputes", async () => {
    mount([d], false)
    expect(await screen.findByText(/Ann Smith/)).toBeTruthy()
    expect(screen.getByText(/The client: Wrong customer/)).toBeTruthy()
    expect(screen.getByText(/1 account is under dispute/)).toBeTruthy()
  })

  it("says so when there are none", async () => {
    mount([], false)
    expect(await screen.findByText(/No account is under dispute/)).toBeTruthy()
  })

  it("switches the hold on", async () => {
    mount([], false)
    const box = (await screen.findByLabelText(/Do not allow a new payment plan/)) as HTMLInputElement
    await waitFor(() => expect(box.disabled).toBe(false))
    fireEvent.click(box)
    await waitFor(() => expect(api.put).toHaveBeenCalled())
    expect(api.put.mock.calls[0][1]).toEqual({ holdEnforced: true })
  })

  it("lets only an administrator change the hold", async () => {
    mount([], true, false)
    const box = (await screen.findByLabelText(/Do not allow a new payment plan/)) as HTMLInputElement
    expect(box.disabled).toBe(true)
    expect(screen.getByText(/Only an administrator can change this/)).toBeTruthy()
  })
})
