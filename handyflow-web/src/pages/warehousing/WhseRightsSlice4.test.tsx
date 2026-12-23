// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import WhseLocationsTab from "./WhseLocationsTab"
import WhseReplenTab from "./WhseReplenTab"

const get = vi.fn()
let perms: string[] = []
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: vi.fn(), put: vi.fn(), delete: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({
  usePermission: (p: string) => perms.includes(p),
  usePermissions: (ps: string[]) => ps.some(p => perms.includes(p)),
}))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

const location = { id: "l1", code: "A-01", zone: "Dry", description: null, capacityUnits: 10, active: true, locationType: "PALLET" }
const serve = () => get.mockImplementation(async (u: string) => ({ data: u.endsWith("/replenishment/rules") ? [{ id: "R1", clientId: "C1", clientName: "Acme", itemId: "I1", sku: "WID-1", itemDescription: "Widget", locationId: "L1", locationCode: "A-01-01", minQty: 10, maxQty: 40, active: true, faceAvailable: 3, inbound: 0, reserveAvailable: 100, status: "BELOW_MIN" }] : u.endsWith("/warehousing/locations") ? [location] : [] }))

describe("locations rights", () => {
  beforeEach(() => { get.mockReset(); perms = []; serve() })
  afterEach(cleanup)
  const open = async () => { wrap(<WhseLocationsTab />); await waitFor(() => expect(screen.getAllByText("A-01").length).toBeGreaterThan(0)) }

  it("the locations right can add and change but not delete", async () => {
    perms = ["WAREHOUSING_LOCATIONS"]; await open()
    expect(screen.queryByText("Add location")).not.toBeNull()
    expect(document.querySelectorAll("svg.lucide-pencil").length).toBe(1)
    expect(document.querySelectorAll("svg.lucide-trash-2").length).toBe(0)
  })
  it("only an administrator sees delete", async () => {
    perms = ["WAREHOUSING_ADMIN"]; await open()
    expect(document.querySelectorAll("svg.lucide-trash-2").length).toBe(1)
    cleanup(); perms = ["WAREHOUSING_MANAGE"]; await open()
    expect(document.querySelectorAll("svg.lucide-trash-2").length).toBe(0)
    expect(screen.queryByText("Add location")).not.toBeNull()
  })
  it("read-only people and other warehouse rights get no location buttons", async () => {
    for (const p of ["WAREHOUSING_READ", "WAREHOUSING_FLOOR_MAP", "WAREHOUSING_ALERTS"]) {
      cleanup(); perms = [p]; await open()
      expect(screen.queryByText("Add location")).toBeNull()
      expect(document.querySelectorAll("svg.lucide-pencil").length).toBe(0)
      expect(document.querySelectorAll("svg.lucide-power-off").length).toBe(0)
    }
  })
})

describe("replenishment rights", () => {
  beforeEach(() => { get.mockReset(); perms = []; serve() })
  afterEach(cleanup)
  it("the replenishment right, managers and admins can run the sync; read-only and other rights cannot", async () => {
    for (const [p, canRun] of [["WAREHOUSING_REPLENISHMENT", true], ["WAREHOUSING_MANAGE", true], ["WAREHOUSING_ADMIN", true], ["WAREHOUSING_READ", false], ["WAREHOUSING_LOCATIONS", false], ["WAREHOUSING_ALERTS", false]] as const) {
      cleanup(); perms = [p]; wrap(<WhseReplenTab />)
      await waitFor(() => expect(screen.getAllByText(/WID-1/).length).toBeGreaterThan(0))
      expect(screen.queryByText("Create replenishment tasks now") != null).toBe(canRun)
    }
  })
})
