// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import CollAgencyWorkTab from "./CollAgencyWorkTab"

const api = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const perms = vi.hoisted(() => ({ ok: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perms.ok, usePermissions: () => perms.ok }))

const it1 = (o: any) => ({ accountId: "a1", clientId: "c", debtorName: "Ann", accountReference: "R1", balance: 500, reason: "PROMISE_BROKEN", detail: "Promised 5 Dec, nothing received", otherReasons: [], collectorId: null, ...o })
const mount = (data: any) => { api.get.mockResolvedValue({ data: { data } }); render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><CollAgencyWorkTab /></QueryClientProvider>) }

describe("CollAgencyWorkTab", () => {
  beforeEach(() => { perms.ok = true; api.get.mockReset() })
  afterEach(() => cleanup())

  it("shows no access without permission and does not call the server", () => {
    perms.ok = false; mount({ items: [] })
    expect(screen.getByText(/do not have access/)).toBeTruthy()
    expect(api.get).not.toHaveBeenCalled()
  })
  it("groups accounts by reason", async () => {
    mount({ items: [it1({}), it1({ accountId: "a2", debtorName: "Bob", reason: "DISPUTE_OPEN", detail: "Dispute open since 1 Dec" })], total: 2, truncated: false, mine: true, hasCollectorProfile: true })
    expect(await screen.findByText("Open dispute (1)")).toBeTruthy()
    expect(screen.getByText("Broken promise (1)")).toBeTruthy()
    expect(screen.getByText("Bob")).toBeTruthy()
  })
  it("explains when the user has no collector profile", async () => {
    mount({ items: [], total: 0, truncated: false, mine: true, hasCollectorProfile: false })
    expect(await screen.findByText(/not linked to a collector/)).toBeTruthy()
  })
  it("asks the server again when the scope changes", async () => {
    mount({ items: [], total: 0, truncated: false, mine: true, hasCollectorProfile: true })
    await screen.findByText(/Nothing needs your attention/)
    fireEvent.change(screen.getByLabelText("Scope"), { target: { value: "all" } })
    await waitFor(() => expect(api.get).toHaveBeenLastCalledWith("/api/v1/collections-agency/my-work", { params: { scope: "all", staleDays: 14 } }))
  })
})
