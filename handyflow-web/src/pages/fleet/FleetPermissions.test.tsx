import { describe, it, expect, vi, afterEach, beforeEach } from "vitest"
import { render, screen, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import FuelTab from "./FuelTab"
import TripsTab from "./TripsTab"
import { canInArea, FLEET_AREA_PERMISSION } from "./useFleetCan"

let perms = new Set<string>()
const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

beforeEach(() => { get.mockReset(); get.mockImplementation(() => ok({ content: [], totalElements: 0, totalPages: 0 })) })
afterEach(cleanup)

describe("area permissions", () => {
  it("FLEET_MANAGE opens every area; a narrow permission opens only its own", () => {
    for (const area of Object.keys(FLEET_AREA_PERMISSION) as (keyof typeof FLEET_AREA_PERMISSION)[]) {
      expect(canInArea(["FLEET_MANAGE"], area)).toBe(true)
      expect(canInArea(["FLEET_READ"], area)).toBe(false)
    }
    expect(canInArea(["FLEET_TRIP_RECORD"], "trip")).toBe(true)
    expect(canInArea(["FLEET_TRIP_RECORD"], "workshop")).toBe(false)
    expect(canInArea(["FLEET_WORKSHOP_MANAGE"], "vehicle")).toBe(false)
  })
})

describe("buttons follow the area permission", () => {
  it("a read-only user does not see Start Trip or Log Fill-Up", async () => {
    perms = new Set(["FLEET_READ"])
    wrap(<TripsTab />); wrap(<FuelTab />)
    await screen.findAllByText(/./)
    expect(screen.queryByText("Start Trip")).toBeNull()
    expect(screen.queryByText("Log Fill-Up")).toBeNull()
  })
  it("a driver role (trip + fuel record) sees both", async () => {
    perms = new Set(["FLEET_READ", "FLEET_TRIP_RECORD", "FLEET_FUEL_RECORD"])
    wrap(<TripsTab />); wrap(<FuelTab />)
    expect(await screen.findByText("Start Trip")).toBeTruthy()
    expect(await screen.findByText("Log Fill-Up")).toBeTruthy()
  })
  it("a trip-only role does not get the fuel button", async () => {
    perms = new Set(["FLEET_READ", "FLEET_TRIP_RECORD"])
    wrap(<FuelTab />)
    await screen.findAllByText(/./)
    expect(screen.queryByText("Log Fill-Up")).toBeNull()
  })
})
