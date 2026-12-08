import { describe, it, expect, vi, afterEach, beforeEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import TripsTab from "./TripsTab"

const get = vi.fn(), post = vi.fn()
let canRecord = true
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => canRecord }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })
const vehicles = [{ id: "v1", registration: "CA 1", make: "Isuzu", model: "NPR", status: "AVAILABLE", currentOdometer: 1000 }]
const drivers = [{ id: "d1", firstName: "Thabo", lastName: "Mokoena" }, { id: "d2", firstName: "Anna", lastName: "Botha" }]
const issued = [{ id: "i1", documentNumber: "LOG-2027-CA1", periodFrom: "2026-03-01", periodTo: "2027-02-28", driverId: null, checkCode: "BA78-16BF-8F01", totalKm: 12000, businessKm: 9000, privateKm: 3000, tripCount: 40, issuedAt: "2026-12-07T10:00:00Z", fileName: "LOG-2027-CA1_2026-03-01_to_2027-02-28.pdf" }]
const page = (c: unknown[]) => ({ content: c, totalElements: c.length, totalPages: 1 })

beforeEach(() => {
  canRecord = true; get.mockReset(); post.mockReset()
  get.mockImplementation((url: string) => url.includes("logbook-issues") ? ok(issued) : url.includes("/drivers") ? ok(page(drivers)) : url.includes("/vehicles") && !url.includes("trips") ? ok(page(vehicles)) : ok(page([])))
  post.mockResolvedValue({ data: { data: {} } })
  URL.createObjectURL = vi.fn(() => "blob:x"); URL.revokeObjectURL = vi.fn()
})
afterEach(cleanup)
const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><TripsTab /></QueryClientProvider>)
const pickVehicle = async () => {
  await screen.findByText(/CA 1 — Isuzu NPR/)
  const sel = screen.getAllByRole("combobox").find(s => (s as HTMLSelectElement).innerHTML.includes("Select vehicle")) as HTMLSelectElement
  fireEvent.change(sel, { target: { value: "v1" } })
}

describe("logbook driver picker", () => {
  it("limits the download to one driver", async () => {
    show(); await pickVehicle()
    await waitFor(() => expect((screen.getByLabelText("Logbook driver") as HTMLSelectElement).innerHTML).toContain("Thabo Mokoena"))
    fireEvent.change(screen.getByLabelText("Logbook driver"), { target: { value: "d2" } })
    get.mockImplementation((url: string) => url.includes("logbook.pdf") ? Promise.resolve({ data: new Blob(["x"]) }) : ok([]))
    fireEvent.click(screen.getByText("PDF"))
    await waitFor(() => expect(get.mock.calls.some(c => String(c[0]).includes("/vehicles/v1/logbook.pdf") && String(c[0]).includes("driverId=d2"))).toBe(true))
  })
  it("asks for the whole vehicle when no driver is picked", async () => {
    show(); await pickVehicle()
    await waitFor(() => expect(screen.getByLabelText("Logbook driver")).toBeTruthy())
    get.mockImplementation((url: string) => url.includes("logbook.pdf") ? Promise.resolve({ data: new Blob(["x"]) }) : ok([]))
    fireEvent.click(screen.getByText("PDF"))
    await waitFor(() => expect(get.mock.calls.some(c => String(c[0]).includes("logbook.pdf"))).toBe(true))
    expect(get.mock.calls.filter(c => String(c[0]).includes("logbook.pdf")).every(c => !String(c[0]).includes("driverId"))).toBe(true)
  })
})

describe("issued logbooks", () => {
  it("lists what was issued and downloads the stored copy", async () => {
    show(); await pickVehicle()
    expect(await screen.findByText("LOG-2027-CA1")).toBeTruthy(); expect(screen.getByText(/check code BA78-16BF-8F01/)).toBeTruthy()
    get.mockImplementation((url: string) => url.includes("/download") ? Promise.resolve({ data: new Blob(["x"]) }) : ok(issued))
    fireEvent.click(screen.getByRole("button", { name: /Download issued LOG-2027-CA1/ }))
    await waitFor(() => expect(get).toHaveBeenCalledWith("/api/v1/fleet/vehicles/v1/logbook-issues/i1/download", { responseType: "blob" }))
  })
  it("asks first, then issues for the chosen period and driver", async () => {
    show(); await pickVehicle(); await screen.findByText("LOG-2027-CA1")
    await waitFor(() => expect((screen.getByLabelText("Logbook driver") as HTMLSelectElement).innerHTML).toContain("Anna Botha"))
    fireEvent.change(screen.getByLabelText("Logbook driver"), { target: { value: "d2" } })
    fireEvent.click(screen.getByRole("button", { name: "Issue logbook" }))
    expect(screen.getByText(/It cannot be changed afterwards/)).toBeTruthy(); expect(post).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole("button", { name: "Yes, issue it" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/vehicles/v1/logbook-issues", expect.objectContaining({ driverId: "d2" }), expect.objectContaining({ headers: expect.objectContaining({ "Idempotency-Key": expect.any(String) }) })))
  })
  it("shows why an issue was refused", async () => {
    post.mockRejectedValue({ response: { data: { message: "There are no completed trips in this period, so there is nothing to issue." } } })
    show(); await pickVehicle(); await screen.findByText("LOG-2027-CA1")
    fireEvent.click(screen.getByRole("button", { name: "Issue logbook" })); fireEvent.click(screen.getByRole("button", { name: "Yes, issue it" }))
    expect((await screen.findByRole("alert")).textContent).toMatch(/no completed trips/)
  })
  it("people who cannot record trips can read but not issue", async () => {
    canRecord = false; show(); await pickVehicle()
    expect(await screen.findByText("LOG-2027-CA1")).toBeTruthy(); expect(screen.queryByRole("button", { name: "Issue logbook" })).toBeNull()
  })
})
