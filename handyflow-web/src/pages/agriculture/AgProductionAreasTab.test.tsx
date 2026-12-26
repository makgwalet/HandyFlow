import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { cleanup, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import AgProductionAreasTab from "./AgProductionAreasTab"

const h = vi.hoisted(() => ({ get: vi.fn(), perms: [] as string[] }))
vi.mock("../../api/client", () => ({ apiClient: { get: h.get, post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn() } }))
vi.mock("../../store/auth.store", () => ({ useAuthStore: (sel: (s: unknown) => unknown) => sel({ user: { userId: "u", permissions: h.perms } }) }))
vi.mock("./agConfirm", () => ({ agConfirm: vi.fn() }))
vi.mock("../../store/toast.store", () => ({ toast: { error: vi.fn(), success: vi.fn() }, errorMessage: (_e: unknown, f: string) => f }))
vi.mock("./AgAreasMap", () => ({ default: () => <div data-testid="map" /> }))

function show() {
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><AgProductionAreasTab farmId="f1" /></QueryClientProvider>)
}

afterEach(cleanup)
beforeEach(() => {
  vi.clearAllMocks(); h.perms = ["AGRICULTURE_READ"]
  h.get.mockImplementation((url: string) => Promise.resolve({ data: url.endsWith("/boundary") ? null : url.endsWith("/area-outlines") ? [] : { content: [{ id: "a1", farmId: "f1", name: "Camp 1", areaType: "CAMP", sizeHectares: 10, capacity: null, soilType: null, status: "ACTIVE", notes: null, createdAt: "x", updatedAt: "x" }], totalElements: 1 } }))
})

describe("AgProductionAreasTab map", () => {
  it("the map is closed until Map is pressed, loads the outlines then, and Hide map closes it", async () => {
    show()
    await screen.findByText("Camp 1")
    expect(screen.queryByTestId("map")).toBeNull()
    expect(h.get).not.toHaveBeenCalledWith("/api/v1/agriculture/farms/f1/area-outlines")
    await userEvent.click(screen.getByRole("button", { name: /Map/ }))
    expect(await screen.findByTestId("map")).toBeTruthy()
    expect(h.get).toHaveBeenCalledWith("/api/v1/agriculture/farms/f1/area-outlines")
    await userEvent.click(screen.getByRole("button", { name: /Hide map/ }))
    expect(screen.queryByTestId("map")).toBeNull()
  })
})
