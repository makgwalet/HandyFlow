// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import CollAgencyAllocationTab from "./CollAgencyAllocationTab"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const perms = vi.hoisted(() => ({ ok: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perms.ok, usePermissions: () => perms.ok }))

const preview = { rows: [{ accountId: "1", debtorName: "Ann", accountReference: "R1", balance: 100, collectorId: "c1", collectorName: "Amy" }], collectors: [{ id: "c1", name: "Amy", openAccounts: 2, openBalance: 50, eligible: true }, { id: "c2", name: "Old", openAccounts: 0, openBalance: 0, eligible: false }], unassigned: 1, truncated: false, problem: null }
const mount = (data: any) => { api.get.mockResolvedValue({ data: { data } }); api.post.mockResolvedValue({ data: { data: { assigned: 1 } } }); render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><CollAgencyAllocationTab /></QueryClientProvider>) }

describe("CollAgencyAllocationTab", () => {
  beforeEach(() => { perms.ok = true; api.get.mockReset(); api.post.mockReset() })
  afterEach(() => cleanup())

  it("shows no access without permission", () => { perms.ok = false; mount(preview); expect(screen.getByText(/do not have access/)).toBeTruthy(); expect(api.get).not.toHaveBeenCalled() })
  it("shows the proposal and the collectors left out", async () => {
    mount(preview)
    expect(await screen.findByText(/1 account has no collector/)).toBeTruthy()
    expect(screen.getByText(/registration has expired: Old/)).toBeTruthy()
    expect(screen.getByText("Assign 1 account")).toBeTruthy()
  })
  it("assigns only when the button is pressed", async () => {
    mount(preview)
    await screen.findByText("Assign 1 account")
    expect(api.post).not.toHaveBeenCalled()
    fireEvent.click(screen.getByText("Assign 1 account"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/collections-agency/allocation/apply"))
    expect(await screen.findByText("1 account assigned.")).toBeTruthy()
  })
  it("has no button when nothing is proposed", async () => {
    mount({ ...preview, rows: [], unassigned: 0 })
    expect(await screen.findByText(/already has a collector/)).toBeTruthy()
    expect(screen.queryByText(/^Assign/)).toBeNull()
  })
  it("shows the server's reason when it cannot assign", async () => {
    mount(preview); api.post.mockRejectedValueOnce({ response: { data: { message: "Not allowed" } } })
    fireEvent.click(await screen.findByText("Assign 1 account"))
    expect(await screen.findByText("Not allowed")).toBeTruthy()
  })
})
