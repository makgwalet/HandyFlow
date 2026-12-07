import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import TanksTab from "./TanksTab"

// Audit "frontend gating": read-only users should not be shown buttons that end in a 403.
const get = vi.fn()
let perms: string[] = []
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: vi.fn(), put: vi.fn(), delete: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: (ps: string[]) => ps.some(p => perms.includes(p)) }))

const tank = { id: "t1", name: "Diesel 1", fuelType: "DIESEL", capacityLitres: 10000, currentLitres: 5000, location: "Yard", active: true }
function mount() {
  get.mockImplementation((url: string) => Promise.resolve({ data: { data: url.endsWith("/api/v1/fuel/tanks") ? [tank] : [] } }))
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(<QueryClientProvider client={qc}><TanksTab /></QueryClientProvider>)
}

describe("TanksTab permission gating", () => {
  beforeEach(() => { get.mockReset() })
  afterEach(cleanup)

  it("read-only user sees the tank but no write buttons", async () => {
    perms = ["FUEL_READ"]
    mount()
    expect(await screen.findByText("Diesel 1")).toBeTruthy()
    for (const t of [/Add Tank/, /Receive/, /Dip Reading/, /^Edit$/, /Deactivate/]) expect(screen.queryByRole("button", { name: t })).toBeNull()
  })

  it("operations user sees receive, edit and deactivate but not the dip (own permission)", async () => {
    perms = ["FUEL_READ", "FUEL_OPERATIONS_MANAGE"]
    mount()
    expect(await screen.findByRole("button", { name: /Receive/ })).toBeTruthy()
    expect(screen.getByRole("button", { name: /Add Tank/ })).toBeTruthy()
    expect(screen.getByRole("button", { name: /^Edit$/ })).toBeTruthy()
    expect(screen.queryByRole("button", { name: /Dip Reading/ })).toBeNull()
  })

  it("a dipper can dip but not receive", async () => {
    perms = ["FUEL_READ", "FUEL_DIP_RECORD"]
    mount()
    expect(await screen.findByRole("button", { name: /Dip Reading/ })).toBeTruthy()
    expect(screen.queryByRole("button", { name: /Receive/ })).toBeNull()
  })
})
