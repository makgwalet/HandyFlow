// Renders every Fleet screen with an empty answer from the server and checks the basics a user relies on:
// the screen draws, and every button, link and field has a name a person (or screen reader) can read.
import { describe, it, expect, vi, afterEach } from "vitest"
import { render, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter } from "react-router-dom"
import type { ComponentType } from "react"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(() => Promise.resolve({ data: { data: [] } })), post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
vi.mock("./LiveMapTab", () => ({ default: () => <div>map</div> }))
vi.mock("./GeofencesTab", () => ({ default: () => <div>geofences</div> }))
vi.mock("./FleetMap", () => ({ default: () => <div>map</div> }))
vi.mock("./GeofenceMap", () => ({ default: () => <div>map</div> }))

const screens: [string, () => Promise<{ default: ComponentType<never> }>][] = [
  ["Dashboard", () => import("./FleetDashboard")], ["Vehicles", () => import("./VehiclesTab")], ["Drivers", () => import("./DriversTab")], ["Equipment", () => import("./EquipmentTab")],
  ["Import", () => import("./FleetImport")], ["Logbook", () => import("./TripsTab")], ["Service history", () => import("./ServicesTab")], ["Fuel log", () => import("./FuelTab")],
  ["Fuel analytics", () => import("./FuelAnalyticsTab")], ["Workshop", () => import("./WorkOrdersTab")], ["Tyres and batteries", () => import("./TyresBatteriesTab")],
  ["Inspections", () => import("./InspectionsTab")], ["Defects", () => import("./DefectsTab")], ["Accidents", () => import("./AccidentsTab")], ["Fines", () => import("./FinesTab")],
  ["Compliance", () => import("./ComplianceTab")], ["Reports", () => import("./ReportsTab")], ["Alerts", () => import("./AlertsTab")], ["Tracking setup", () => import("./TrackingSetupTab")],
  ["Maintenance board", () => import("./MaintenanceBoard")], ["Fuel and energy board", () => import("./FuelEnergyBoard")],
]
afterEach(cleanup)

const nameOf = (el: Element): string => (el.getAttribute("aria-label") || el.getAttribute("title") || el.textContent || "").trim()

describe("every Fleet screen", () => {
  it.each(screens)("%s draws, and every button has a name", async (label, load) => {
    const Screen = (await load()).default as ComponentType<Record<string, unknown>>
    const { container } = render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter><Screen onNavigate={() => {}} /></MemoryRouter></QueryClientProvider>)
    await waitFor(() => expect(container.textContent?.length ?? 0).toBeGreaterThan(0))
    await new Promise(r => setTimeout(r, 30))
    const unnamed = Array.from(container.querySelectorAll("button, a[href]")).filter(b => !nameOf(b)).map(b => b.outerHTML.slice(0, 120))
    expect(unnamed, `${label}: buttons or links with no name`).toEqual([])
    const unlabelled = Array.from(container.querySelectorAll("input:not([type=hidden]):not([type=checkbox]):not([type=radio]), select, textarea"))
      .filter(f => !f.getAttribute("aria-label") && !f.getAttribute("title") && !(f.id && container.querySelector(`label[for="${f.id}"]`)) && !f.closest("label"))
      .map(f => f.outerHTML.slice(0, 120))
    expect(unlabelled, `${label}: fields with no label`).toEqual([])
  })
})

describe("every tab of the vehicle page", () => {
  it("draws, and every button and field has a name", async () => {
    const { fireEvent, screen } = await import("@testing-library/react")
    const VehicleDetail = (await import("./VehicleDetail")).default, { VEHICLE_TABS } = await import("./VehicleDetail")
    const identity = { id: "v1", registration: "CA 1", make: "Toyota", model: "Hilux", year: 2022, status: "AVAILABLE", currentOdometer: 1000, lastServiceKm: 0, serviceIntervalKm: 10000 }
    const { container } = render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter><VehicleDetail vehicleId="v1" identity={identity as never} /></MemoryRouter></QueryClientProvider>)
    const problems: string[] = []
    for (const tab of VEHICLE_TABS) {
      fireEvent.click(screen.getByRole("tab", { name: tab })); await new Promise(r => setTimeout(r, 30))
      for (const b of Array.from(container.querySelectorAll("button, a[href]"))) if (!nameOf(b)) problems.push(`${tab}: ${b.outerHTML.slice(0, 100)}`)
      for (const f of Array.from(container.querySelectorAll("input:not([type=hidden]):not([type=checkbox]):not([type=radio]):not([type=file]), select, textarea")))
        if (!f.getAttribute("aria-label") && !f.getAttribute("title") && !(f.id && container.querySelector(`label[for="${f.id}"]`)) && !f.closest("label")) problems.push(`${tab} field: ${f.outerHTML.slice(0, 100)}`)
    }
    expect(problems).toEqual([])
  })
})
