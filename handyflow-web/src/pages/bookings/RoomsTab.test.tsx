import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import RoomsTab from "./RoomsTab"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }))
vi.mock("./access", () => ({ useBookingsAccess: () => ({ canSetup: true }) }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>
const put = apiClient.put as unknown as ReturnType<typeof vi.fn>

const rooms = [{ id: "r1", name: "Chair 1", active: true }, { id: "r2", name: "Chair 2", active: true }]
const services = [{ id: "s1", name: "Haircut" }, { id: "s2", name: "Consult" }]

function show() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><RoomsTab /></QueryClientProvider>)
}

describe("rooms screen", () => {
  beforeEach(() => {
    vi.clearAllMocks()
    get.mockImplementation(async (url: string) => {
      if (url === "/api/v1/bookings/rooms") return { data: { data: rooms } }
      if (url === "/api/v1/bookings/services") return { data: { data: services } }
      if (url === "/api/v1/bookings/services/s1/rooms") return { data: { data: ["r1"] } }
      return { data: { data: [] } }
    })
    post.mockResolvedValue({ data: {} }); put.mockResolvedValue({ data: {} })
  })
  afterEach(() => cleanup())

  it("lists the rooms and says what each service needs", async () => {
    show()
    expect(await screen.findByText("Needs Chair 1 to be free.")).toBeTruthy()
    expect(screen.getByText("No room needed. Bookings for this service only need a person.")).toBeTruthy()
    expect(screen.getAllByText("Chair 2").length).toBeGreaterThan(0)
  })

  it("refuses a repeated room name without calling the server", async () => {
    show()
    await screen.findByText("Needs Chair 1 to be free.")
    fireEvent.change(screen.getByLabelText("New room name"), { target: { value: "chair 1" } })
    fireEvent.click(screen.getByText("Add room"))
    expect(screen.getByRole("alert").textContent).toContain("already have a room")
    expect(post).not.toHaveBeenCalled()
  })

  it("adds a room", async () => {
    show()
    await screen.findByText("Needs Chair 1 to be free.")
    fireEvent.change(screen.getByLabelText("New room name"), { target: { value: " Chair 3 " } })
    fireEvent.click(screen.getByText("Add room"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookings/rooms", { name: "Chair 3" }))
  })

  it("saves the rooms a service uses only after a change", async () => {
    show()
    await screen.findByText("Needs Chair 1 to be free.")
    expect(screen.queryByText("Save for Haircut")).toBeNull()
    fireEvent.click(screen.getByLabelText("Haircut uses Chair 2"))
    expect(screen.getByText("Needs one of these to be free: Chair 1, Chair 2.")).toBeTruthy()
    fireEvent.click(screen.getByText("Save for Haircut"))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/bookings/services/s1/rooms", ["r1", "r2"]))
  })

  it("switches a room off", async () => {
    show()
    await screen.findByText("Needs Chair 1 to be free.")
    fireEvent.click(screen.getAllByText("Switch off")[0])
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/bookings/rooms/r1", { name: "Chair 1", active: false }))
  })
})
