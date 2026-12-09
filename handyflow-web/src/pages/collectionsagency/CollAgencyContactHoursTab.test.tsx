// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import CollAgencyContactHoursTab from "./CollAgencyContactHoursTab"

const api = vi.hoisted(() => ({ get: vi.fn(), put: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const perms = vi.hoisted(() => ({ admin: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perms.admin, usePermissions: () => perms.admin }))

const rule = (o: any = {}) => ({ enabled: true, earliestHour: 6, latestHour: 21, allowSunday: false, zone: "Africa/Johannesburg", sourceNote: "Council FAQ", verifiedByCounsel: false, ...o })

function mount(r: any, flagged: any[] = [], admin = true) {
  perms.admin = admin
  api.get.mockImplementation((url: string) => Promise.resolve({ data: url.endsWith("/out-of-hours") ? flagged : r }))
  api.put.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><CollAgencyContactHoursTab /></QueryClientProvider>)
}

describe("CollAgencyContactHoursTab", () => {
  beforeEach(() => vi.clearAllMocks())
  afterEach(() => cleanup())

  it("lists contacts outside the hours with the reason", async () => {
    mount(rule(), [{ id: "c1", debtorAccountId: "d1", contactDate: "2026-12-06", contactTime: "22:15:00", contactMethod: "PHONE", recordedByUserName: "Thandi", reason: "Too late: contact is not permitted after 21:00." }])
    expect(await screen.findByText(/Too late: contact is not permitted after 21:00/)).toBeTruthy()
    expect(screen.getByText(/2026-12-06 22:15/)).toBeTruthy()
  })

  it("says so when the rule is off and lists nothing", async () => {
    mount(rule({ enabled: false }))
    expect(await screen.findByText(/Switch the rule on to see contacts/)).toBeTruthy()
  })

  it("warns that the values are not confirmed by a lawyer", async () => {
    mount(rule())
    expect(await screen.findByText(/not been confirmed by a lawyer/)).toBeTruthy()
  })

  it("saves the changed hours", async () => {
    mount(rule())
    const latest = await screen.findByLabelText(/Latest hour/)
    await waitFor(() => expect((latest as HTMLInputElement).value).toBe("21"))
    fireEvent.change(latest, { target: { value: "20" } })
    fireEvent.click(screen.getByText("Save rule"))
    await waitFor(() => expect(api.put).toHaveBeenCalled())
    expect(api.put.mock.calls[0][1]).toMatchObject({ latestHour: 20, earliestHour: 6 })
  })

  it("blocks saving back-to-front hours", async () => {
    mount(rule())
    const latest = await screen.findByLabelText(/Latest hour/)
    await waitFor(() => expect((latest as HTMLInputElement).value).toBe("21"))
    fireEvent.change(latest, { target: { value: "5" } })
    expect(await screen.findByText(/earliest hour must be before/)).toBeTruthy()
    expect((screen.getByText("Save rule") as HTMLButtonElement).disabled).toBe(true)
  })

  it("is read-only for people who are not administrators", async () => {
    mount(rule(), [], false)
    expect(await screen.findByText(/Only an administrator can change this rule/)).toBeTruthy()
    expect(screen.queryByText("Save rule")).toBeNull()
  })
})
