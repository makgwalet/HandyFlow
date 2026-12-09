// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import WriteOffPendingTab from "./WriteOffPendingTab"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const perms = vi.hoisted(() => ({ ok: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perms.ok, usePermissions: () => perms.ok }))
vi.mock("../../store/auth.store", () => ({ useAuthStore: (sel: any) => sel({ user: { userId: "u1" } }) }))

const row = (o: any = {}) => ({ id: "r1", caseId: "c1", caseNumber: "DC-1", debtorName: "Ann", outstanding: 900, amount: 400, reason: "Untraceable", requestedBy: "u2", requestedAt: "2026-12-01T08:00:00Z", ...o })
const mount = (rows: any[]) => { api.get.mockResolvedValue({ data: { data: rows } }); api.post.mockResolvedValue({ data: {} }); render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><WriteOffPendingTab /></QueryClientProvider>) }

describe("WriteOffPendingTab", () => {
  beforeEach(() => { perms.ok = true; api.get.mockReset(); api.post.mockReset() })
  afterEach(() => cleanup())

  it("does not load for someone without admin access", () => { perms.ok = false; mount([]); expect(screen.getByText(/Only supervisors/)).toBeTruthy(); expect(api.get).not.toHaveBeenCalled() })
  it("says when nothing is waiting", async () => { mount([]); expect(await screen.findByText(/No write-off requests are waiting/)).toBeTruthy() })
  it("shows the case and approves from the list", async () => {
    mount([row()])
    expect(await screen.findByText("DC-1")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Approve write-off" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/write-off-requests/r1/approve", {}))
  })
  it("offers cancel only on your own request", async () => {
    mount([row(), row({ id: "r2", caseNumber: "DC-2", requestedBy: "u1" })])
    await screen.findByText("DC-2")
    expect(screen.getAllByRole("button", { name: "Cancel my request" })).toHaveLength(1)
    fireEvent.click(screen.getByRole("button", { name: "Cancel my request" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/write-off-requests/r2/cancel"))
  })
  it("declines only with a reason", async () => {
    mount([row()])
    fireEvent.click(await screen.findByRole("button", { name: "Decline" }))
    const send = screen.getByRole("button", { name: "Send" }) as HTMLButtonElement
    expect(send.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason for declining"), { target: { value: "Not justified" } })
    fireEvent.click(send)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/write-off-requests/r1/reject", { note: "Not justified" }))
  })
})
