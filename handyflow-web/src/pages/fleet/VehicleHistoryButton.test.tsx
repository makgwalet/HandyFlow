import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import VehicleDetail from "./VehicleDetail"

const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => p === "FLEET_READ" }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })

beforeEach(() => { get.mockReset(); get.mockImplementation(() => ok([])); URL.createObjectURL = vi.fn(() => "blob:x"); URL.revokeObjectURL = vi.fn() })
afterEach(cleanup)

describe("vehicle history button", () => {
  it("is there for a read-only user and asks the server for the history PDF", async () => {
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><VehicleDetail vehicleId="v1" identity={{ registration: "ABC123MP" }} /></QueryClientProvider>)
    fireEvent.click(await screen.findByText("History PDF"))
    await waitFor(() => expect(get).toHaveBeenCalledWith("/api/v1/fleet/vehicles/v1/history.pdf", { responseType: "blob" }))
  })
})
