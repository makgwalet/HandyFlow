import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import FuelSettingsCard from "./FuelSettingsCard"
import { fuelSettingsBody, fuelSettingsFormOf, fuelSettingsProblem, fuelSettingsSummary } from "./fuelSettings.logic"

const put = vi.fn()
type Args = unknown[]
let perms = new Set<string>()
vi.mock("../../api/client", () => ({ apiClient: { put: (...a: Args) => put(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
const base = { expectedLitresPer100Km: null, tolerancePercent: 20, usingDefaultTolerance: true }
const show = (s = base) => render(<QueryClientProvider client={new QueryClient()}><FuelSettingsCard vehicleId="v1" settings={s} /></QueryClientProvider>)
beforeEach(() => { perms = new Set(["FLEET_READ", "FLEET_MANAGE"]); put.mockReset(); put.mockResolvedValue({ data: { data: {} } }) })
afterEach(cleanup)

describe("fuel settings rules", () => {
  it("blank means own average and the default tolerance", () => {
    expect(fuelSettingsBody({ expected: "", tolerance: "" })).toEqual({ expectedLitresPer100Km: null, tolerancePercent: null })
    expect(fuelSettingsBody({ expected: "32.5", tolerance: "15" })).toEqual({ expectedLitresPer100Km: 32.5, tolerancePercent: 15 })
    expect(fuelSettingsFormOf({ expectedLitresPer100Km: 30, tolerancePercent: 25, usingDefaultTolerance: false })).toEqual({ expected: "30", tolerance: "25" })
  })
  it("keeps to the server's limits", () => {
    expect(fuelSettingsProblem({ expected: "0", tolerance: "" })).toMatch(/above 0/)
    expect(fuelSettingsProblem({ expected: "250", tolerance: "" })).toMatch(/200/)
    expect(fuelSettingsProblem({ expected: "", tolerance: "4" })).toMatch(/5 to 100/)
    expect(fuelSettingsProblem({ expected: "", tolerance: "12.5" })).toMatch(/whole number/)
    expect(fuelSettingsProblem({ expected: "30", tolerance: "20" })).toBeNull()
  })
  it("describes what the vehicle is measured against", () => {
    expect(fuelSettingsSummary(base)).toBe("Measured against this vehicle's own average, flagged when 20% over (default).")
    expect(fuelSettingsSummary({ expectedLitresPer100Km: 30, tolerancePercent: 15, usingDefaultTolerance: false })).toBe("Measured against 30 L/100 km, flagged when 15% over.")
  })
})

describe("fuel settings card", () => {
  it("saves the figures", async () => {
    show(); fireEvent.change(screen.getByLabelText("Expected litres per 100 km"), { target: { value: "34" } })
    fireEvent.change(screen.getByLabelText("Tolerance percent"), { target: { value: "15" } })
    fireEvent.click(screen.getByRole("button", { name: "Save fuel settings" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/fleet/vehicles/v1/fuel-settings", { expectedLitresPer100Km: 34, tolerancePercent: 15 }))
    expect(await screen.findByText("Fuel settings saved.")).toBeTruthy()
  })
  it("will not send a figure the server would refuse", () => {
    show(); fireEvent.change(screen.getByLabelText("Tolerance percent"), { target: { value: "2" } })
    expect((screen.getByRole("button", { name: "Save fuel settings" }) as HTMLButtonElement).disabled).toBe(true)
    expect(screen.getByText(/5 to 100/)).toBeTruthy()
  })
  it("shows the server's reason when saving fails", async () => {
    put.mockRejectedValue({ response: { data: { message: "Vehicle not found" } } }); show()
    fireEvent.click(screen.getByRole("button", { name: "Save fuel settings" }))
    expect((await screen.findByRole("alert")).textContent).toBe("Vehicle not found")
  })
  it("read-only users see the setting but cannot change it", () => {
    perms = new Set(["FLEET_READ"]); show()
    expect(screen.getByText(/own average/)).toBeTruthy(); expect(screen.queryByRole("button", { name: "Save fuel settings" })).toBeNull()
  })
})
