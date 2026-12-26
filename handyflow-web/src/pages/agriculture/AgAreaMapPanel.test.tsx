import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import AgAreaMapPanel from "./AgAreaMapPanel"

const h = vi.hoisted(() => ({ confirm: vi.fn(), get: vi.fn(), put: vi.fn(), del: vi.fn(), perms: [] as string[], boundary: null as unknown }))

vi.mock("../../api/client", () => ({ apiClient: { get: h.get, post: vi.fn(), put: h.put, patch: vi.fn(), delete: h.del } }))
vi.mock("../../store/auth.store", () => ({ useAuthStore: (sel: (s: unknown) => unknown) => sel({ user: { userId: "u", permissions: h.perms } }) }))
vi.mock("./agConfirm", () => ({ agConfirm: h.confirm }))
vi.mock("../../store/toast.store", () => ({ toast: { error: vi.fn(), success: vi.fn() }, errorMessage: (e: { response?: { data?: { message?: string } } }, f: string) => e?.response?.data?.message ?? f }))
// the real map needs a browser; this stand-in lets a test click, move and remove corners
vi.mock("./AgAreasMap", () => ({
  default: (p: { outlines: { name: string }[]; boundary: unknown; drawingAreaId: string | null; draft: [number, number][]; onClick: (c: [number, number]) => void; onMove: (i: number, c: [number, number]) => void; onRemove: (i: number) => void }) => (
    <div data-testid="map" data-boundary={p.boundary ? "yes" : "no"} data-drawing={p.drawingAreaId ?? ""} data-draft={JSON.stringify(p.draft)}>
      {p.outlines.map(o => <span key={o.name}>{o.name}</span>)}
      <button onClick={() => p.onClick([p.draft.length + 1, p.draft.length + 1])}>click map</button>
      <button onClick={() => p.onMove(0, [9, 9])}>move first</button>
      <button onClick={() => p.onRemove(0)}>remove first</button>
    </div>),
}))

const AREAS = [{ id: "a1", name: "Camp 1", sizeHectares: 10 }, { id: "a2", name: "Camp 2", sizeHectares: null }]
const OUTLINE = { areaId: "a1", name: "Camp 1", areaType: "CAMP", status: "ACTIVE", typedHectares: 10, mappedHectares: 12, updatedAt: "x", points: [{ latitude: 1, longitude: 1 }, { latitude: 2, longitude: 2 }, { latitude: 3, longitude: 1 }] }

const BOUNDARY = { farmId: "f1", typedHectares: 500, mappedHectares: 450.5, updatedAt: "x", points: [{ latitude: 0, longitude: 0 }, { latitude: 0, longitude: 5 }, { latitude: 5, longitude: 5 }] }

function show() {
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><AgAreaMapPanel farmId="f1" areas={AREAS} farmCentre={null} /></QueryClientProvider>)
}
const draft = () => JSON.parse(screen.getByTestId("map").getAttribute("data-draft") ?? "[]") as number[][]

afterEach(cleanup)
beforeEach(() => {
  vi.clearAllMocks(); h.perms = ["AGRICULTURE_READ", "AGRICULTURE_FARM_SETUP_MANAGE"]; h.confirm.mockResolvedValue(true)
  h.boundary = BOUNDARY
  h.get.mockImplementation((url: string) => Promise.resolve({ data: url.endsWith("/boundary") ? h.boundary : [OUTLINE] })); h.put.mockResolvedValue({ data: {} }); h.del.mockResolvedValue({ data: {} })
})

describe("AgAreaMapPanel", () => {
  it("lists the drawn outlines with the mapped area beside the typed size, and the areas not drawn yet", async () => {
    show()
    expect(await screen.findByText("Mapped 12.00 ha, typed 10.00 ha: larger by 2.00 ha (20%).")).toBeTruthy()
    expect(screen.getByText("Not drawn yet: Camp 2.")).toBeTruthy()
    expect(h.get).toHaveBeenCalledWith("/api/v1/agriculture/farms/f1/area-outlines")
  })

  it("a person who cannot edit the farm setup sees the map but no way to draw, redraw or remove", async () => {
    h.perms = ["AGRICULTURE_READ"]
    show()
    await screen.findByTestId("map")
    expect(screen.queryByRole("button", { name: "Start drawing" })).toBeNull()
    expect(screen.queryByRole("button", { name: "Redraw" })).toBeNull()
    expect(screen.queryByRole("button", { name: "Remove outline" })).toBeNull()
  })

  it("drawing: Save stays off until 3 corners, then sends the corners to that area's outline and closes the drawing", async () => {
    show()
    await screen.findByTestId("map")
    await userEvent.selectOptions(screen.getByLabelText("Area to draw"), "a2")
    await userEvent.click(screen.getByRole("button", { name: "Start drawing" }))
    const save = screen.getByRole("button", { name: "Save outline" }) as HTMLButtonElement
    expect(save.disabled).toBe(true)
    expect(screen.getByText("Click at least 3 corners (0 so far).")).toBeTruthy()
    for (let i = 0; i < 3; i++) await userEvent.click(screen.getByRole("button", { name: "click map" }))
    expect(draft()).toEqual([[1, 1], [2, 2], [3, 3]])
    expect(save.disabled).toBe(false)
    const loads = h.get.mock.calls.length
    await userEvent.click(save)
    await waitFor(() => expect(h.put).toHaveBeenCalledWith("/api/v1/agriculture/production-areas/a2/outline",
      { points: [{ latitude: 1, longitude: 1 }, { latitude: 2, longitude: 2 }, { latitude: 3, longitude: 3 }] }))
    await waitFor(() => expect(screen.queryByRole("button", { name: "Save outline" })).toBeNull())
    await waitFor(() => expect(h.get.mock.calls.length).toBeGreaterThan(loads))   // the outlines are loaded again
  })

  it("corners can be moved, removed and undone while drawing", async () => {
    show()
    await screen.findByTestId("map")
    await userEvent.selectOptions(screen.getByLabelText("Area to draw"), "a2")
    await userEvent.click(screen.getByRole("button", { name: "Start drawing" }))
    for (let i = 0; i < 3; i++) await userEvent.click(screen.getByRole("button", { name: "click map" }))
    await userEvent.click(screen.getByRole("button", { name: "move first" }))
    expect(draft()[0]).toEqual([9, 9])
    await userEvent.click(screen.getByRole("button", { name: "remove first" }))
    expect(draft()).toEqual([[2, 2], [3, 3]])
    await userEvent.click(screen.getByRole("button", { name: "Undo last corner" }))
    expect(draft()).toEqual([[2, 2]])
  })

  it("Redraw starts from the saved corners; Cancel leaves the saved outline alone", async () => {
    show()
    await userEvent.click(await screen.findByRole("button", { name: "Redraw" }))
    expect(draft()).toEqual([[1, 1], [2, 2], [3, 1]])
    expect(screen.getByTestId("map").getAttribute("data-drawing")).toBe("a1")
    await userEvent.click(screen.getByRole("button", { name: "Cancel" }))
    expect(h.put).not.toHaveBeenCalled()
    expect(screen.getByTestId("map").getAttribute("data-drawing")).toBe("")
  })

  it("a refused outline shows the server's reason and keeps the drawing", async () => {
    h.put.mockRejectedValue({ response: { status: 400, data: { message: "The sides of the outline cross each other." } } })
    show()
    await userEvent.click(await screen.findByRole("button", { name: "Redraw" }))
    await userEvent.click(screen.getByRole("button", { name: "Save outline" }))
    expect((await screen.findByRole("alert")).textContent).toContain("cross each other")
    expect(screen.getByRole("button", { name: "Save outline" })).toBeTruthy()
  })

  it("removing an outline asks first, and removes only the outline", async () => {
    show()
    const removeBtn = await screen.findByRole("button", { name: "Remove outline" })
    const loads = h.get.mock.calls.length
    await userEvent.click(removeBtn)
    await waitFor(() => expect(h.del).toHaveBeenCalledWith("/api/v1/agriculture/production-areas/a1/outline"))
    await waitFor(() => expect(h.get.mock.calls.length).toBeGreaterThan(loads))
    expect(h.confirm).toHaveBeenCalled()
    h.del.mockClear(); h.confirm.mockResolvedValue(false)
    await userEvent.click(await screen.findByRole("button", { name: "Remove outline" }))
    await waitFor(() => expect(h.confirm).toHaveBeenCalledTimes(2))
    expect(h.del).not.toHaveBeenCalled()
  })

  it("shows the farm boundary beside the typed total, and no boundary row when none is drawn", async () => {
    show()
    expect(await screen.findByText("Mapped 450.50 ha, typed 500.00 ha: smaller by 49.50 ha (10%).")).toBeTruthy()
    expect(screen.getByTestId("map").getAttribute("data-boundary")).toBe("yes")
    cleanup(); h.boundary = null; show()
    await screen.findByTestId("map")
    expect(screen.queryByText("Farm boundary")).toBeNull()
    expect(screen.getByTestId("map").getAttribute("data-boundary")).toBe("no")
  })

  it("the whole farm boundary can be drawn from the same list and is saved to the farm's boundary route", async () => {
    h.boundary = null
    show()
    await screen.findByTestId("map")
    await userEvent.selectOptions(screen.getByLabelText("Area to draw"), "__farm__")
    await userEvent.click(screen.getByRole("button", { name: "Start drawing" }))
    expect(screen.getByText(/Drawing the farm boundary/)).toBeTruthy()
    for (let i = 0; i < 3; i++) await userEvent.click(screen.getByRole("button", { name: "click map" }))
    await userEvent.click(screen.getByRole("button", { name: "Save outline" }))
    await waitFor(() => expect(h.put).toHaveBeenCalledWith("/api/v1/agriculture/farms/f1/boundary",
      { points: [{ latitude: 1, longitude: 1 }, { latitude: 2, longitude: 2 }, { latitude: 3, longitude: 3 }] }))
    await waitFor(() => expect(h.get.mock.calls.filter(c => String(c[0]).endsWith("/boundary")).length).toBeGreaterThan(1))   // the boundary is loaded again
  })

  it("Redraw boundary starts from the saved corners; Remove boundary asks first and removes only the boundary", async () => {
    show()
    await userEvent.click(await screen.findByRole("button", { name: "Redraw boundary" }))
    expect(draft()).toEqual([[0, 0], [0, 5], [5, 5]])
    expect(screen.getByTestId("map").getAttribute("data-drawing")).toBe("__farm__")
    await userEvent.click(screen.getByRole("button", { name: "Cancel" }))
    await userEvent.click(screen.getByRole("button", { name: "Remove boundary" }))
    await waitFor(() => expect(h.del).toHaveBeenCalledWith("/api/v1/agriculture/farms/f1/boundary"))
    expect(h.del).not.toHaveBeenCalledWith("/api/v1/agriculture/production-areas/a1/outline")
    expect(h.confirm).toHaveBeenCalled()
  })

  it("without the farm setup right the boundary is shown but cannot be redrawn or removed", async () => {
    h.perms = ["AGRICULTURE_READ"]
    show()
    await screen.findByText("Farm boundary")
    expect(screen.queryByRole("button", { name: "Redraw boundary" })).toBeNull()
    expect(screen.queryByRole("button", { name: "Remove boundary" })).toBeNull()
  })

  it("waits for the boundary as well as the outlines before showing the map", async () => {
    h.get.mockImplementation((url: string) => (url.endsWith("/boundary") ? new Promise(() => undefined) : Promise.resolve({ data: [OUTLINE] })))
    show()
    expect(await screen.findByText("Loading the map…")).toBeTruthy()
    await waitFor(() => expect(h.get).toHaveBeenCalledTimes(2))
    await new Promise(r => setTimeout(r, 50))   // the outlines have arrived; the boundary has not
    expect(screen.getByText("Loading the map…")).toBeTruthy()
    expect(screen.queryByTestId("map")).toBeNull()
  })
})
