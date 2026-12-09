// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import CollAgencyPrescriptionTab from "./CollAgencyPrescriptionTab"

const api = vi.hoisted(() => ({ get: vi.fn(), put: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const perms = vi.hoisted(() => ({ admin: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perms.admin, usePermissions: () => perms.admin }))

const settings = (o: any = {}) => ({ enabled: true, years: 3, warnDays: 90, paymentsInterrupt: false, sourceNote: "Counsel", verifiedByCounsel: false, ...o })
const row = (o: any = {}) => ({ accountId: "a1", clientId: "c1", debtorName: "Ann Smith", accountReference: "R-1", currentBalance: 500, status: "IN_PROGRESS", originalDebtDate: "2023-12-20",
  assessment: { countingFrom: "2023-12-20", expiryDate: "2026-12-20", daysLeft: 11, band: "EXPIRING" }, ...o })
function mount(s: any, w: any, admin = true) {
  perms.admin = admin
  api.get.mockImplementation((url: string) => Promise.resolve({ data: url.endsWith("/settings") ? s : w }))
  api.put.mockResolvedValue({ data: {} }); api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><CollAgencyPrescriptionTab /></QueryClientProvider>)
}

describe("CollAgencyPrescriptionTab", () => {
  beforeEach(() => { api.get.mockReset(); api.put.mockReset(); api.post.mockReset() })
  afterEach(() => cleanup())

  it("lists accounts close to the limit with the days left", async () => {
    mount(settings(), { enabled: true, rows: [row(), row({ accountId: "a2", debtorName: "Bob", assessment: { countingFrom: "2022-01-01", expiryDate: "2025-01-01", daysLeft: -707, band: "EXPIRED" } })], unknownCount: 0 })
    expect(await screen.findByText(/Ann Smith/)).toBeTruthy()
    expect(screen.getByText(/Close to the limit · 11 days left/)).toBeTruthy()
    expect(screen.getByText(/May be time-barred · Passed 707 days ago/)).toBeTruthy()
  })

  it("says how many accounts cannot be checked", async () => {
    mount(settings(), { enabled: true, rows: [], unknownCount: 4 })
    expect(await screen.findByText(/4 open accounts have no debt date/)).toBeTruthy()
    expect(screen.getByText(/No open account is past or close to the limit/)).toBeTruthy()
  })

  it("asks to switch on when the watch is off", async () => {
    mount(settings({ enabled: false }), { enabled: false, rows: [], unknownCount: 0 })
    expect(await screen.findByText(/Switch the watch on to see accounts/)).toBeTruthy()
  })

  it("warns that the values are not confirmed by a lawyer and that this is not a legal opinion", async () => {
    mount(settings(), { enabled: true, rows: [], unknownCount: 0 })
    expect(await screen.findByText(/not been confirmed by a lawyer/)).toBeTruthy()
    expect(screen.getByText(/not a legal opinion/)).toBeTruthy()
  })

  it("saves changed years", async () => {
    mount(settings(), { enabled: true, rows: [], unknownCount: 0 })
    const years = await screen.findByLabelText(/Years before/)
    await waitFor(() => expect((years as HTMLInputElement).value).toBe("3"))
    fireEvent.change(years, { target: { value: "5" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.put).toHaveBeenCalled())
    expect(api.put.mock.calls[0][1]).toMatchObject({ years: 5, warnDays: 90, enabled: true })
  })

  it("records something that restarts the clock, with a note", async () => {
    mount(settings(), { enabled: true, rows: [row()], unknownCount: 0 })
    fireEvent.click(await screen.findByText("Record something that restarts the clock"))
    const save = screen.getAllByText("Save").at(-1) as HTMLButtonElement // the settings Save comes first; the row form is last
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("What happened"), { target: { value: "Acknowledged in writing" } })
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(api.post).toHaveBeenCalled())
    expect(api.post.mock.calls[0][0]).toMatch(/debtor-accounts\/a1\/prescription-events$/)
    expect(api.post.mock.calls[0][1]).toMatchObject({ note: "Acknowledged in writing" })
  })

  it("is read-only for people who are not administrators", async () => {
    mount(settings(), { enabled: true, rows: [], unknownCount: 0 }, false)
    expect(await screen.findByText(/Only an administrator can change these settings/)).toBeTruthy()
  })
})
