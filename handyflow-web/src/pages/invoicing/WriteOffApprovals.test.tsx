import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, cleanup } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { WriteOffApprovals, WriteOffSettingsPanel } from "./WriteOffApprovals"

const get = vi.fn(), put = vi.fn()
let perms: string[] = []
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), put: (...a: unknown[]) => put(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.includes(p) }))
vi.mock("../../store/auth.store", () => ({ useAuthStore: (sel: (s: unknown) => unknown) => sel({ user: { userId: "me" } }) }))
const wrap = (ui: React.ReactNode) => render(<MemoryRouter><QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider></MemoryRouter>)
const row = (o: Record<string, unknown> = {}) => ({ id: "w1", invoiceId: "i1", invoiceNumber: "INV-7", amount: 250, reason: "Closed down", status: "REQUESTED", requestedBy: "other", requestedAt: "2026-11-20T10:00:00", ...o })

beforeEach(() => { get.mockReset(); put.mockReset(); perms = ["CREDIT_NOTE_APPROVE", "SETTINGS_MANAGE"] })
afterEach(cleanup)

describe("write-off approvals and settings", () => {
  it("lists what others have asked for, and hides the user's own requests", async () => {
    get.mockResolvedValue({ data: { data: [row(), row({ id: "w2", requestedBy: "me", invoiceNumber: "INV-8" })] } })
    wrap(<WriteOffApprovals />)
    expect(await screen.findByText(/INV-7/)).toBeTruthy()
    expect(screen.queryByText(/INV-8/)).toBeNull()
  })
  it("shows nothing without the approval permission, and does not ask", () => {
    perms = []
    const { container } = wrap(<WriteOffApprovals />)
    expect(container.textContent).toBe("")
    expect(get).not.toHaveBeenCalled()
  })
  it("settings say the time limit is to be confirmed with a tax adviser, and save both values", async () => {
    get.mockResolvedValue({ data: { data: { vatPaymentsBasis: false, reliefYears: 5 } } })
    put.mockResolvedValue({ data: { data: {} } })
    wrap(<WriteOffSettingsPanel />)
    expect(await screen.findByText(/confirmed it with your tax adviser/)).toBeTruthy()
    screen.getByText("Save settings").click()
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/invoicing/write-offs/settings", { vatPaymentsBasis: false, reliefYears: 5 }))
  })
})
