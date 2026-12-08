import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import PlanCard from "./PlanCard"
import OdometerSyncCard from "./OdometerSyncCard"
import { isFleetPlan, nonPoweredLine, usedPercent, vehicleLine, worthShowing, type FleetPlan } from "./fleetPlan.logic"
import { body, changed, problem, toForm, type OdometerSync } from "./odometerSync.logic"

const get = vi.fn(), put = vi.fn()
let perms = new Set<string>()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), put: (...a: unknown[]) => put(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const plan = (o: Partial<FleetPlan> = {}): FleetPlan => ({ tier: "Starter", mode: "enforce", poweredVehicles: 12, poweredCap: 15, trailers: 3, implementsInService: 1, nonPoweredAssets: 4, level: "NOTICE", message: "12 of 15 vehicles used (80% or more).", telematicsAddOn: false, features: [], ...o })
const sync = (o: Partial<OdometerSync> = {}): OdometerSync => ({ enabled: false, maxJumpKm: 2000, mismatches: [], ...o })
beforeEach(() => { perms = new Set(["FLEET_READ", "FLEET_ADMIN"]); get.mockReset(); put.mockReset(); put.mockResolvedValue({ data: { data: {} } }) })
afterEach(cleanup)

describe("plan rules", () => {
  it("recognises only a real plan answer", () => {
    expect(isFleetPlan(plan())).toBe(true); expect(isFleetPlan({})).toBe(false); expect(isFleetPlan(null)).toBe(false); expect(isFleetPlan([])).toBe(false)
  })
  it("reads the meter", () => {
    expect(usedPercent(plan())).toBe(80); expect(usedPercent(plan({ poweredVehicles: 40 }))).toBe(100); expect(usedPercent(plan({ poweredCap: null }))).toBeNull()
    expect(vehicleLine(plan())).toBe("12 of 15 vehicles"); expect(vehicleLine(plan({ poweredCap: null, poweredVehicles: 1 }))).toBe("1 vehicle")
    expect(nonPoweredLine(plan())).toBe("3 trailers, 1 implement"); expect(nonPoweredLine(plan({ trailers: 0, implementsInService: 0 }))).toBeNull()
  })
  it("says nothing for a company with no plan and nothing to count", () => {
    expect(worthShowing(plan({ tier: "None", level: "UNLIMITED", poweredCap: null, nonPoweredAssets: 0 }))).toBe(false)
    expect(worthShowing(plan({ tier: "None", level: "UNLIMITED", poweredCap: null, nonPoweredAssets: 2 }))).toBe(true)
    expect(worthShowing(plan())).toBe(true)
  })
})

describe("plan card", () => {
  it("shows the plan, the meter and the warning", async () => {
    get.mockResolvedValue({ data: { data: plan() } }); wrap(<PlanCard />)
    expect(await screen.findByText("Fleet plan: Starter")).toBeTruthy()
    expect(screen.getByText("12 of 15 vehicles · 3 trailers, 1 implement")).toBeTruthy()
    expect(screen.getByRole("progressbar").getAttribute("aria-valuenow")).toBe("80")
    expect(screen.getByRole("note").textContent).toMatch(/80% or more/)
  })
  it("at the limit it says what still works", async () => {
    get.mockResolvedValue({ data: { data: plan({ poweredVehicles: 15, level: "AT_LIMIT", message: "You are using all 15 vehicles." }) } }); wrap(<PlanCard />)
    expect(await screen.findByText(/Trips, inspections, fuel, accidents and reports keep working/)).toBeTruthy()
  })
  it("shows nothing when the server has no plan answer", async () => {
    get.mockResolvedValue({ data: { data: {} } }); const { container } = wrap(<PlanCard />)
    await waitFor(() => expect(get).toHaveBeenCalled()); expect(container.textContent).toBe("")
  })
  it("shows nothing when the call fails", async () => {
    get.mockRejectedValue(new Error("403")); const { container } = wrap(<PlanCard />)
    await waitFor(() => expect(get).toHaveBeenCalled()); expect(container.textContent).toBe("")
  })
})

describe("odometer sync rules", () => {
  it("keeps the jump limit within the server's bounds", () => {
    expect(problem({ enabled: true, maxJumpKm: "49" })).toMatch(/between 50 and 20000/)
    expect(problem({ enabled: true, maxJumpKm: "20001" })).toMatch(/between/)
    expect(problem({ enabled: true, maxJumpKm: "" })).toMatch(/whole number/)
    expect(problem({ enabled: true, maxJumpKm: "12.5" })).toMatch(/whole number/)
    expect(problem({ enabled: true, maxJumpKm: "2000" })).toBeNull()
  })
  it("builds the request and notices changes", () => {
    expect(body({ enabled: true, maxJumpKm: "1500" })).toEqual({ enabled: true, maxJumpKm: 1500 })
    expect(changed(toForm(sync()), sync())).toBe(false); expect(changed({ enabled: true, maxJumpKm: "2000" }, sync())).toBe(true)
  })
})

describe("odometer sync card", () => {
  it("switches it on and saves the limit", async () => {
    get.mockResolvedValue({ data: { data: sync() } }); wrap(<OdometerSyncCard />)
    fireEvent.click(await screen.findByLabelText("Update odometers from tracker readings"))
    fireEvent.change(screen.getByLabelText("Largest jump accepted"), { target: { value: "1500" } })
    fireEvent.click(screen.getByRole("button", { name: "Save" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/fleet/telematics/odometer-sync", { enabled: true, maxJumpKm: 1500 }))
    expect(await screen.findByText("Saved")).toBeTruthy()
  })
  it("will not save an unchanged setting or a limit the server would refuse", async () => {
    get.mockResolvedValue({ data: { data: sync() } }); wrap(<OdometerSyncCard />)
    const save = (await screen.findByRole("button", { name: "Save" })) as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Largest jump accepted"), { target: { value: "10" } })
    expect(save.disabled).toBe(true); expect(screen.getByText(/between 50 and 20000/)).toBeTruthy()
  })
  it("lists the vehicles whose tracker is not being used", async () => {
    get.mockResolvedValue({ data: { data: sync({ enabled: true, mismatches: [{ vehicleId: "v1", registration: "CA 1", vehicleKm: 100, trackerKm: 90000, outcome: "TOO_FAR", message: "The tracker reads 90000 km, which is more than the jump limit." }] }) } })
    wrap(<OdometerSyncCard />)
    expect(await screen.findByText("Tracker too far ahead")).toBeTruthy(); expect(screen.getByText("CA 1")).toBeTruthy(); expect(screen.getByText(/90000 km/)).toBeTruthy()
  })
  it("shows the server's reason when saving fails", async () => {
    get.mockResolvedValue({ data: { data: sync() } }); put.mockRejectedValue({ response: { data: { message: "The jump limit must be between 50 and 20000 km." } } }); wrap(<OdometerSyncCard />)
    fireEvent.click(await screen.findByLabelText("Update odometers from tracker readings")); fireEvent.click(screen.getByRole("button", { name: "Save" }))
    expect((await screen.findByRole("alert")).textContent).toMatch(/between 50 and 20000/)
  })
  it("only an administrator can change it", async () => {
    perms = new Set(["FLEET_READ"]); get.mockResolvedValue({ data: { data: sync() } }); wrap(<OdometerSyncCard />)
    expect(await screen.findByText(/Only a fleet administrator/)).toBeTruthy(); expect(screen.queryByRole("button", { name: "Save" })).toBeNull()
    expect((screen.getByLabelText("Update odometers from tracker readings") as HTMLInputElement).disabled).toBe(true)
  })
  it("shows nothing when the server has no answer", async () => {
    get.mockResolvedValue({ data: { data: {} } }); const { container } = wrap(<OdometerSyncCard />)
    await waitFor(() => expect(get).toHaveBeenCalled()); expect(container.textContent).toBe("")
  })
})
