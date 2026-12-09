// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import OptOutTab from "./OptOutTab"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const perms = vi.hoisted(() => ({ manage: true, admin: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => (p === "DEBTCOLLECTION_ADMIN" ? perms.admin : perms.manage) }))

const row = { id: "o1", contactValue: "ann@example.com", channel: null, reason: "asked us to stop", source: "STAFF", recordedByUserName: "Sam", createdAt: "2026-12-01T08:00:00Z", revokedAt: null, revokeReason: null }
const mount = (rows: any[]) => { api.get.mockResolvedValue({ data: { data: rows } }); api.post.mockResolvedValue({ data: {} }); render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><OptOutTab /></QueryClientProvider>) }

describe("OptOutTab", () => {
  beforeEach(() => { perms.manage = true; perms.admin = true; api.get.mockReset(); api.post.mockReset() })
  afterEach(() => cleanup())

  it("shows no access and does not load without permission", () => { perms.manage = false; perms.admin = false; mount([]); expect(screen.getByText(/do not have access/)).toBeTruthy(); expect(api.get).not.toHaveBeenCalled() })
  it("lists the register", async () => { mount([row]); expect(await screen.findByText("ann@example.com")).toBeTruthy(); expect(screen.getAllByText("All channels").length).toBeGreaterThan(1) })
  it("adds an entry only when valid", async () => {
    mount([])
    await screen.findByText("Nobody is on the register.")
    const add = screen.getByRole("button", { name: "Add" }) as HTMLButtonElement
    expect(add.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Email or phone"), { target: { value: "0821234567" } })
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "asked us to stop" } })
    fireEvent.change(screen.getByLabelText("Channel"), { target: { value: "SMS" } })
    fireEvent.click(add)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/communication-opt-outs", { contact: "0821234567", channel: "SMS", reason: "asked us to stop" }))
  })
  it("lifts only with a reason, and only for a supervisor", async () => {
    mount([row])
    fireEvent.click(await screen.findByRole("button", { name: "Lift" }))
    const ok = screen.getByRole("button", { name: "Confirm" }) as HTMLButtonElement
    expect(ok.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason for lifting"), { target: { value: "Debtor asked to be contacted" } })
    fireEvent.click(ok)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/communication-opt-outs/o1/revoke", { reason: "Debtor asked to be contacted" }))
    cleanup(); perms.admin = false; mount([row])
    await screen.findByText("ann@example.com")
    expect(screen.queryByRole("button", { name: "Lift" })).toBeNull()
  })
  it("filters by search text", async () => {
    mount([row, { ...row, id: "o2", contactValue: "0821234567" }])
    await screen.findByText("0821234567")
    fireEvent.change(screen.getByLabelText("Search"), { target: { value: "ann@" } })
    expect(screen.queryByText("0821234567")).toBeNull()
  })
})
