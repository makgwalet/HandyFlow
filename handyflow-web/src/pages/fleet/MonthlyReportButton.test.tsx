import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import FleetDashboard from "./FleetDashboard"

const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: vi.fn(), patch: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })

beforeEach(() => {
  get.mockReset()
  get.mockImplementation((url: string) => url.includes("/cost-summary")
    ? ok([{ vehicleId: "1", registration: "ABC123MP", make: "", model: "", totalServiceCost: 0, totalFuelCost: 0, totalOtherCost: 0, totalCost: 5000, totalKm: 100, costPerKm: 50 }])
    : ok({ content: [] }))
  URL.createObjectURL = vi.fn(() => "blob:x"); URL.revokeObjectURL = vi.fn()
})
afterEach(cleanup)

describe("monthly report button", () => {
  it("asks the server for the monthly report PDF", async () => {
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><FleetDashboard onNavigate={() => {}} /></QueryClientProvider>)
    fireEvent.click(await screen.findByText("Last month report PDF"))
    await waitFor(() => expect(get).toHaveBeenCalledWith("/api/v1/fleet/monthly-report.pdf", { responseType: "blob" }))
  })
})
