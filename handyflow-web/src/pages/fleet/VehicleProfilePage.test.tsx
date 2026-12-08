import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom"
import VehicleProfilePage from "./VehicleProfilePage"
import { tabFromQuery } from "./VehicleDetail"

const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: vi.fn(), put: vi.fn(), patch: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
vi.mock("./VehicleDetail", async () => {
  const actual = await vi.importActual<typeof import("./VehicleDetail")>("./VehicleDetail")
  return { ...actual, default: ({ vehicleId, initialTab, onTabChange }: { vehicleId: string; initialTab?: string; onTabChange?: (t: string) => void }) =>
    <div data-testid="detail">detail of {vehicleId} on {initialTab}<button onClick={() => onTabChange?.("Maintenance")}>go maintenance</button></div> }
})
const Where = () => <div data-testid="where">{useLocation().pathname + useLocation().search}</div>
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })
const vehicle = { id: "v1", registration: "CA 123 456", make: "Toyota", model: "Hilux", year: 2022, colour: "White", dailyRate: 850, status: "AVAILABLE", assignedDriverName: "John Mokoena", currentOdometer: 50000, notes: "Keys at gate" }
const show = (path: string) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={[path]}>
  <Routes><Route path="/fleet/vehicles/:vehicleId" element={<><VehicleProfilePage /><Where /></>} /></Routes></MemoryRouter></QueryClientProvider>)
beforeEach(() => { get.mockReset(); get.mockImplementation((u: string) => u.endsWith("/vehicles/v1") ? ok(vehicle) : Promise.reject(new Error("nope"))) })
afterEach(cleanup)

describe("vehicle page", () => {
  it("shows the registration, what it is, the facts and the actions", async () => {
    show("/fleet/vehicles/v1")
    expect(await screen.findByRole("heading", { name: "CA 123 456" })).toBeTruthy()
    expect(screen.getByText(/Toyota Hilux 2022/)).toBeTruthy()
    expect(screen.getByLabelText("CA 123 456 key facts").textContent).toContain("John Mokoena")
    expect(screen.getByLabelText("CA 123 456 key facts").textContent).toMatch(/White/); expect(screen.getByLabelText("CA 123 456 key facts").textContent).toMatch(/R 850/)
    expect(screen.getByText("Keys at gate")).toBeTruthy()
    expect(screen.getByText("Assign driver")).toBeTruthy(); expect(screen.getByText("Change status")).toBeTruthy()
    expect(screen.getByText("All vehicles").getAttribute("href")).toBe("/fleet/vehicles")
  })
  it("opens on the tab named in the address and writes the tab back", async () => {
    show("/fleet/vehicles/v1?tab=Fuel%20%26%20Usage")
    expect((await screen.findByTestId("detail")).textContent).toContain("on Fuel & Usage")
    fireEvent.click(screen.getByText("go maintenance"))
    await waitFor(() => expect(screen.getByTestId("where").textContent).toBe("/fleet/vehicles/v1?tab=Maintenance"))
  })
  it("says so when the vehicle cannot be opened", async () => {
    show("/fleet/vehicles/zzz")
    expect(await screen.findByText("Vehicle not found")).toBeTruthy(); expect(screen.getByRole("alert")).toBeTruthy()
    expect(screen.getByText("All vehicles")).toBeTruthy()
  })
  it("reads the tab from a link, falling back to Overview", () => {
    expect(tabFromQuery("?tab=Maintenance")).toBe("Maintenance"); expect(tabFromQuery("?tab=Nonsense")).toBe("Overview"); expect(tabFromQuery("")).toBe("Overview")
  })
})
