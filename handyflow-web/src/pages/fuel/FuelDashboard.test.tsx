import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import FuelDashboard from "./FuelDashboard"
import { refused } from "../../test/serverReplies"
import type { StayDtosCapacityView as CapacityView } from "../../api/generated/fuel"

const { server } = await vi.hoisted(async () => ({ server: (await import("../../test/serverReplies")).fakeServer<import("../../api/generated/fuel").Replies>() }))
vi.mock("../../api/client", () => ({ apiClient: server.client }))

const RETAIL = "GET /api/v1/fuel/forecourt/summary", OCCUPANCY = "GET /api/v1/fuel/truck-stop/stays/occupancy", CAPACITY = "GET /api/v1/fuel/truck-stop/stays/capacity"
const capacity: CapacityView = { from: "2026-11-18", bays: 8, nights: [], overstays: [] }
const nav = vi.fn()

function reply() {
  server.on("GET /api/v1/fuel/dashboard-summary", { today: "2026-11-18", monthLitres: 1000, monthDispatches: 2, monthReceipts: 1, dailyLitres: [1, 2], negativeVarianceReadings: 0, openDeliveries: 0, inTransitDeliveries: 0, overdueDeliveries: 0, nextDeliveries: [] })
  server.on("GET /api/v1/fuel/tanks", [])
  server.on(RETAIL, { days: 7, shifts: 3, litres: 4000, sales: 90000, variance: -20, flaggedShifts: 1, byFuel: [] })
  server.on(OCCUPANCY, { date: "2026-11-18", inYard: 5, arrivals: 2, departures: 1, bays: 8, free: 3 })
  server.on(CAPACITY, capacity)
}
function mount() {
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><FuelDashboard onNavigate={nav} /></QueryClientProvider>)
}

describe("FuelDashboard retail and yard tiles", () => {
  beforeEach(() => { server.reset(); nav.mockReset(); reply() })
  afterEach(cleanup)

  it("shows retail takings and the yard, and each opens its tab", async () => {
    mount()
    expect(await screen.findByText(/90.000/)).toBeTruthy()
    expect(screen.getByText(/1 flagged/)).toBeTruthy()
    expect(screen.getByText("5 in the yard")).toBeTruthy()
    expect(screen.getByText(/3 of 8 bays free/)).toBeTruthy()
    fireEvent.click(screen.getByText("Retail takings, last 7 days")); expect(nav).toHaveBeenCalledWith("forecourt")
    fireEvent.click(screen.getByText("Truck stop yard")); expect(nav).toHaveBeenCalledWith("truck-stop")
  })

  it("leaves out a division the company does not run, without calling it an error", async () => {
    server.on(RETAIL, refused(403)); server.on(OCCUPANCY, refused(404)); mount()
    expect(await screen.findByText("Total stock")).toBeTruthy()
    await new Promise(r => setTimeout(r, 30))
    expect(screen.queryByText("Retail takings, last 7 days")).toBeNull()
    expect(screen.queryByText("Truck stop yard")).toBeNull()
  })

  it("shows a real failure on the tile instead of hiding it", async () => {
    server.on(RETAIL, refused(500)); mount()
    expect(await screen.findByText("Could not load")).toBeTruthy()
    expect(screen.getByText("Retail takings, last 7 days")).toBeTruthy()
  })

  it("flags an overstaying truck in the yard tile", async () => {
    server.on(CAPACITY, { ...capacity, overstays: [{ id: "x", vehicleRegistration: "GP 1", plannedDeparture: "2026-11-16", daysOver: 2 }] }); mount()
    expect(await screen.findByText(/1 overstaying/)).toBeTruthy()
  })

  it("still shows the yard when the capacity view fails", async () => {
    server.on(CAPACITY, refused(500)); mount()
    expect(await screen.findByText("5 in the yard")).toBeTruthy()
  })
})
