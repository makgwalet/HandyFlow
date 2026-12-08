import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import EquipmentProfile from "./EquipmentProfile"
import { emptyMeters, isHoursBased, meterBody, meterProblem, profileBody, profileFormOf, profileProblem, serviceLine } from "./equipmentProfile.logic"

const get = vi.fn(), post = vi.fn(), put = vi.fn()
type Args = unknown[]
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: Args) => get(...a), post: (...a: Args) => post(...a), put: (...a: Args) => put(...a) } }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })
const profile = (o: object = {}) => ({
  vehicleId: "t1", registration: "TRC001MP", make: "John Deere", model: "6120", configured: true, assetClass: "TRACTOR", engineHours: 1200, ptoHours: 800, hydraulicHours: 300, operatingRatePerHour: 180,
  targetHoursPerDay: 8, costPerEngineHour: 95, serviceIntervalHours: 250, lastServiceHours: 1000, hoursUntilService: 50, dueByHours: false, dueForService: false, siteName: "North farm",
  axleConfiguration: null, operatorCompetency: null, notes: null, coupledToVehicleId: null, coupledToRegistration: null, trailers: [], attachments: [], ...o })
const hosts = [{ id: "t1", registration: "TRC001MP" }, { id: "h1", registration: "TRK777GP" }]
const changed = vi.fn(), close = vi.fn()
const open = (canEdit = true) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><EquipmentProfile vehicleId="t1" registration="TRC001MP" hosts={hosts} canEdit={canEdit} onClose={close} onChanged={changed} /></QueryClientProvider>)
let state = profile()
beforeEach(() => {
  for (const m of [get, post, put, changed, close]) m.mockReset()
  state = profile()
  get.mockImplementation((u: string) => u.endsWith("/meters") ? ok({ content: [{ recordedAt: "2026-12-01T08:00:00Z", engineHours: 1190, ptoHours: 790, hydraulicHours: 295 }] })
    : u.endsWith("/utilisation") ? ok({ dataQuality: "OK", engineHoursWorked: 60, workingDays: 5, availableHours: 40, utilisationPercent: 150, chargeOutValue: 10800, litresPerHour: 9.5 }) : ok(state))
  put.mockResolvedValue({ data: { data: {} } }); post.mockResolvedValue({ data: { data: {} } })
})
afterEach(cleanup)

describe("equipment rules", () => {
  it("only hour-based classes use service hours", () => { expect(isHoursBased("TRACTOR")).toBe(true); expect(isHoursBased("TRAILER")).toBe(false) })
  it("checks the profile numbers", () => {
    const f = profileFormOf({ ...profile(), configured: true })
    expect(profileProblem(f)).toBeNull()
    expect(profileProblem({ ...f, targetHoursPerDay: "30" })).toMatch(/between 0.5 and 24/)
    expect(profileProblem({ ...f, serviceIntervalHours: "12.5" })).toMatch(/whole number/)
    expect(profileProblem({ ...f, operatingRatePerHour: "-1" })).toMatch(/rate/)
    expect(profileBody({ ...f, siteName: " " })).toMatchObject({ siteName: null, serviceIntervalHours: 250, assetClass: "TRACTOR" })
  })
  it("meters only count up and sub-meters stay under engine hours", () => {
    expect(meterProblem(emptyMeters(), 1200)).toMatch(/at least one/)
    expect(meterProblem({ ...emptyMeters(), engineHours: "1100" }, 1200)).toMatch(/cannot go down/)
    expect(meterProblem({ ...emptyMeters(), ptoHours: "1300" }, 1200)).toMatch(/PTO/)
    expect(meterProblem({ ...emptyMeters(), engineHours: "1250", hydraulicHours: "1300" }, 1200)).toMatch(/Hydraulic/)
    expect(meterProblem({ ...emptyMeters(), engineHours: "1250" }, 1200)).toBeNull()
    expect(meterBody({ engineHours: "1250", ptoHours: "", hydraulicHours: "" })).toEqual({ engineHours: 1250, ptoHours: null, hydraulicHours: null })
  })
  it("says where the service stands", () => {
    expect(serviceLine({ serviceIntervalHours: null, hoursUntilService: null, dueByHours: false, dueForService: false })).toMatch(/No hour-based/)
    expect(serviceLine({ serviceIntervalHours: 250, hoursUntilService: -12, dueByHours: true, dueForService: true })).toMatch(/overdue by 12/)
    expect(serviceLine({ serviceIntervalHours: 250, hoursUntilService: 50, dueByHours: false, dueForService: false })).toMatch(/Next service in 50/)
  })
})

describe("equipment panel", () => {
  it("shows the meters, the service line and the month's use", async () => {
    open(); expect(await screen.findByText(/Next service in 50 hours/)).toBeTruthy()
    expect(screen.getByText(/Engine 1200 h/)).toBeTruthy()
    expect(await screen.findByText(/150% used/)).toBeTruthy()
  })
  it("saves the profile", async () => {
    open(); await screen.findByText(/Next service/)
    fireEvent.change(screen.getByLabelText("Service every (hours)"), { target: { value: "300" } })
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/fleet/vehicles/t1/equipment", expect.objectContaining({ assetClass: "TRACTOR", serviceIntervalHours: 300, lastServiceHours: 1000 })))
  })
  it("records readings and shows the server's refusal", async () => {
    open(); await screen.findByText(/Next service/)
    fireEvent.change(screen.getByLabelText("Engine hours"), { target: { value: "1250" } })
    fireEvent.click(screen.getByRole("button", { name: "Record readings" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/vehicles/t1/equipment/meters", { engineHours: 1250, ptoHours: null, hydraulicHours: null }))
    post.mockRejectedValueOnce({ response: { data: { message: "Readings must be in time order" } } })
    fireEvent.change(screen.getByLabelText("Engine hours"), { target: { value: "1260" } })
    fireEvent.click(screen.getByRole("button", { name: "Record readings" }))
    expect((await screen.findByRole("alert")).textContent).toMatch(/time order/)
  })
  it("blocks a reading that goes backwards before sending", async () => {
    open(); await screen.findByText(/Next service/)
    fireEvent.change(screen.getByLabelText("Engine hours"), { target: { value: "1100" } })
    expect((screen.getByRole("button", { name: "Record readings" }) as HTMLButtonElement).disabled).toBe(true)
    expect(screen.getByText(/cannot go down/)).toBeTruthy()
  })
  it("restarts the service interval", async () => {
    open(); await screen.findByText(/Next service/)
    fireEvent.click(screen.getByRole("button", { name: "Service done" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/vehicles/t1/equipment/service-done", {}))
  })
  it("couples and uncouples a trailer", async () => {
    state = profile({ assetClass: "TRAILER", serviceIntervalHours: null, hoursUntilService: null }); open()
    await screen.findByText(/Not coupled to a truck/)
    fireEvent.change(screen.getByLabelText("Truck to couple to"), { target: { value: "h1" } })
    fireEvent.click(screen.getByRole("button", { name: "Couple" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/vehicles/t1/equipment/couple", { hostVehicleId: "h1" }))
    cleanup(); state = profile({ assetClass: "TRAILER", coupledToVehicleId: "h1", coupledToRegistration: "TRK777GP" }); open()
    fireEvent.click(await screen.findByRole("button", { name: "Uncouple" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/vehicles/t1/equipment/uncouple"))
  })
  it("a plain road vehicle gets a profile prompt and no meters", async () => {
    state = profile({ configured: false, assetClass: null }); open()
    expect(await screen.findByText(/plain road vehicle/)).toBeTruthy(); expect(screen.queryByText("Hour meters")).toBeNull()
  })
  it("a read-only user cannot save or record", async () => {
    open(false); await screen.findByText(/Next service/)
    for (const n of ["Save profile", "Record readings", "Service done"]) expect(screen.queryByRole("button", { name: n })).toBeNull()
  })
})
