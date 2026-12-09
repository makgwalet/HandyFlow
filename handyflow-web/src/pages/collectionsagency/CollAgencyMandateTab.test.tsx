// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import CollAgencyMandateTab from "./CollAgencyMandateTab"

const api = vi.hoisted(() => ({ get: vi.fn(), put: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const perms = vi.hoisted(() => ({ admin: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perms.admin, usePermissions: () => perms.admin }))

const view = (status: string, m: any = {}) => ({ id: "m1", clientId: "c1", status, mandate: { startDate: "2026-01-01", endDate: "2026-12-31", scopeNote: null, minSettlementPct: 60, maxPlanMonths: 12, enforced: true, documentReference: "M-7", ...m } })

function mount(current: any, admin = true) {
  perms.admin = admin
  api.get.mockImplementation((url: string) => Promise.resolve({ data: url.endsWith("/history") ? (current ? [current] : []) : current }))
  api.put.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><CollAgencyMandateTab clientId="c1" /></QueryClientProvider>)
}

describe("CollAgencyMandateTab", () => {
  beforeEach(() => vi.clearAllMocks())
  afterEach(() => cleanup())

  it("says nothing is checked when there is no mandate", async () => {
    mount(null)
    expect(await screen.findByText(/No mandate is recorded for this client. Nothing is checked/)).toBeTruthy()
  })

  it("shows an expired enforced mandate and what it blocks", async () => {
    mount(view("EXPIRED"))
    expect(await screen.findByText("Expired")).toBeTruthy()
    expect(screen.getByText(/refused until a new mandate is recorded/)).toBeTruthy()
  })

  it("saves a changed limit", async () => {
    mount(view("ACTIVE"))
    const months = await screen.findByLabelText(/Longest payment plan/)
    await waitFor(() => expect((months as HTMLInputElement).value).toBe("12"))
    fireEvent.change(months, { target: { value: "6" } })
    fireEvent.click(screen.getByText("Save mandate"))
    await waitFor(() => expect(api.put).toHaveBeenCalled())
    expect(api.put.mock.calls[0][1]).toMatchObject({ maxPlanMonths: 6, minSettlementPct: 60, enforced: true, documentReference: "M-7" })
  })

  it("blocks enforcing without the signed reference", async () => {
    mount(view("ACTIVE", { documentReference: null }))
    expect(await screen.findByText(/reference of the signed mandate before enforcing/)).toBeTruthy()
    expect((screen.getByText("Save mandate") as HTMLButtonElement).disabled).toBe(true)
  })

  it("is read-only without admin", async () => {
    mount(view("ACTIVE"), false)
    expect(await screen.findByText(/Only an administrator can change the mandate/)).toBeTruthy()
    expect(screen.queryByText("Save mandate")).toBeNull()
  })
})
