import { describe, it, expect, vi, afterEach, beforeEach } from "vitest"
import { render, screen, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import TripsTab from "./TripsTab"

const get = vi.fn()
const post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })
const vehicles = [{ id: "v1", registration: "CA 1", make: "Isuzu", model: "NPR", status: "AVAILABLE", currentOdometer: 1000 }]

beforeEach(() => {
  get.mockReset(); post.mockReset()
  get.mockImplementation((url: string) => ok(url.includes("vehicles") && !url.includes("trips")
    ? { content: vehicles, totalElements: 1, totalPages: 1 } : { content: [], totalElements: 0, totalPages: 0 }))
})
afterEach(cleanup)

describe("trip type is a forced choice", () => {
  it("offers Business, Private and Commute and refuses to start without one", async () => {
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><TripsTab /></QueryClientProvider>)
    fireEvent.click(await screen.findByText("Start Trip"))
    expect(await screen.findByText("Commute")).toBeTruthy()
    const buttons = screen.getAllByText("Start Trip")
    fireEvent.click(buttons[buttons.length - 1])
    expect(await screen.findByText("Choose Business, Private or Commute")).toBeTruthy()
    expect(post).not.toHaveBeenCalled()
  })
})
