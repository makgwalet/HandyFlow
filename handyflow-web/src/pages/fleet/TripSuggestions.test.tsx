import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import TripSuggestions from "./TripSuggestions"
import { confirmBody, confirmProblem, durationLabel, emptyConfirm, isSettings, isSuggestion, type TripSuggestion } from "./tripSuggestions.logic"

const get = vi.fn(), post = vi.fn(), put = vi.fn()
let perms = new Set<string>()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: (...a: unknown[]) => put(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const sug = (o: Partial<TripSuggestion> = {}): TripSuggestion => ({ id: "s1", vehicleId: "v1", registration: "CA 123 456", driverId: null, driverName: "T Driver",
  startAt: "2026-12-06T06:00:00Z", endAt: "2026-12-06T07:30:00Z", startOdometer: 1000, endOdometer: 1060, distanceKm: 60, status: "PENDING", ...o })
const serve = (enabled: boolean, rows: TripSuggestion[]) => get.mockImplementation((url: string) =>
  Promise.resolve({ data: { data: url.endsWith("/settings") ? { enabled, pending: rows.length } : { content: rows } } }))
beforeEach(() => { perms = new Set(["FLEET_READ", "FLEET_MANAGE"]); get.mockReset(); post.mockReset(); put.mockReset(); post.mockResolvedValue({ data: { data: {} } }); put.mockResolvedValue({ data: { data: {} } }) })
afterEach(cleanup)

describe("trip suggestion rules", () => {
  it("recognises real answers only", () => {
    expect(isSuggestion(sug())).toBe(true); expect(isSuggestion({})).toBe(false); expect(isSuggestion(null)).toBe(false)
    expect(isSettings({ enabled: false, pending: 0 })).toBe(true); expect(isSettings({})).toBe(false)
  })
  it("needs a type and a purpose", () => {
    expect(confirmProblem(emptyConfirm())).toMatch(/Business, Private or Commute/)
    expect(confirmProblem({ tripType: "BUSINESS", purpose: "  " })).toMatch(/what the trip was for/)
    expect(confirmProblem({ tripType: "PRIVATE", purpose: "x".repeat(301) })).toMatch(/300/)
    expect(confirmProblem({ tripType: "BUSINESS", purpose: "Client visit" })).toBeNull()
    expect(confirmBody({ tripType: "BUSINESS", purpose: " Client visit " })).toEqual({ tripType: "BUSINESS", purpose: "Client visit" })
  })
  it("words the duration", () => {
    expect(durationLabel("2026-12-06T06:00:00Z", "2026-12-06T07:30:00Z")).toBe("1 h 30 min")
    expect(durationLabel("2026-12-06T06:00:00Z", "2026-12-06T06:20:00Z")).toBe("20 min")
  })
})

describe("trip suggestions panel", () => {
  it("shows nothing when it is off and the person is not an administrator", async () => {
    serve(false, []); const { container } = wrap(<TripSuggestions />)
    await waitFor(() => expect(get).toHaveBeenCalled()); expect(container.textContent).toBe("")
  })
  it("lets an administrator switch it on", async () => {
    perms.add("FLEET_ADMIN"); serve(false, []); wrap(<TripSuggestions />)
    fireEvent.click(await screen.findByLabelText("Suggest trips from tracker data"))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/fleet/trip-suggestions/settings", { enabled: true }))
  })
  it("lists waiting trips and adds one to the logbook with an idempotency key", async () => {
    serve(true, [sug()]); wrap(<TripSuggestions />)
    expect(await screen.findByText("CA 123 456")).toBeTruthy(); expect(screen.getByText("60 km")).toBeTruthy()
    fireEvent.click(screen.getByText("Add to logbook"))
    expect((screen.getByText("Confirm") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Trip type"), { target: { value: "BUSINESS" } })
    fireEvent.change(screen.getByLabelText("Trip purpose"), { target: { value: "Client visit" } })
    fireEvent.click(screen.getByText("Confirm"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/trip-suggestions/s1/confirm", { tripType: "BUSINESS", purpose: "Client visit" },
      expect.objectContaining({ headers: expect.objectContaining({ "Idempotency-Key": expect.any(String) }) })))
  })
  it("dismisses a trip", async () => {
    serve(true, [sug()]); wrap(<TripSuggestions />)
    fireEvent.click(await screen.findByText("Dismiss"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/trip-suggestions/s1/dismiss", {}))
  })
  it("hides the buttons from someone who cannot record trips", async () => {
    perms = new Set(["FLEET_READ"]); serve(true, [sug()]); wrap(<TripSuggestions />)
    expect(await screen.findByText("CA 123 456")).toBeTruthy(); expect(screen.queryByText("Add to logbook")).toBeNull()
  })
  it("shows the server's refusal", async () => {
    serve(true, [sug()]); post.mockRejectedValue({ response: { data: { message: "A logbook trip already covers part of this time." } } }); wrap(<TripSuggestions />)
    fireEvent.click(await screen.findByText("Add to logbook"))
    fireEvent.change(screen.getByLabelText("Trip type"), { target: { value: "PRIVATE" } })
    fireEvent.change(screen.getByLabelText("Trip purpose"), { target: { value: "Home" } })
    fireEvent.click(screen.getByText("Confirm"))
    expect(await screen.findByRole("alert")).toBeTruthy()
  })
})
