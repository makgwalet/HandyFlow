import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import OdometerCorrectionPanel from "./OdometerCorrection"
import { correctionBody, correctionProblem } from "./odometerCorrection.logic"

const get = vi.fn(), post = vi.fn()
let perms = new Set<string>()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })
const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><OdometerCorrectionPanel vehicleId="v1" current={1500000} /></QueryClientProvider>)

beforeEach(() => { perms = new Set(["FLEET_READ", "FLEET_ADMIN"]); get.mockReset(); post.mockReset(); get.mockImplementation(() => ok([])); post.mockResolvedValue({ data: { data: {} } }) })
afterEach(cleanup)

describe("odometer correction rules", () => {
  it("checks the value and the reason", () => {
    expect(correctionProblem(1000, "", "long enough reason")).toMatch(/Enter/)
    expect(correctionProblem(1000, "-5", "long enough reason")).toMatch(/negative/)
    expect(correctionProblem(1000, "1000", "long enough reason")).toMatch(/already/)
    expect(correctionProblem(1000, "900", "typo")).toMatch(/Say why/)
    expect(correctionProblem(1000, "9000000", "long enough reason")).toMatch(/beyond/)
    expect(correctionProblem(1000, "900", "Typed an extra digit")).toBeNull()
  })
  it("sends a number and a trimmed reason", () => {
    expect(correctionBody("150000", "  Typo on 3 Nov ")).toEqual({ odometer: 150000, reason: "Typo on 3 Nov" })
  })
})

describe("odometer correction panel", () => {
  it("is hidden from a non-admin with no history", async () => {
    perms = new Set(["FLEET_READ", "FLEET_MANAGE"])
    const { container } = show()
    await waitFor(() => expect(get).toHaveBeenCalled())
    expect(container.textContent).toBe("")
  })
  it("sends the correction", async () => {
    show()
    fireEvent.click(await screen.findByText("Correct odometer"))
    fireEvent.change(screen.getByLabelText("Correct odometer reading"), { target: { value: "150000" } })
    fireEvent.change(screen.getByLabelText("Reason for correction"), { target: { value: "Typed an extra digit" } })
    fireEvent.click(screen.getByText("Save correction"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/vehicles/v1/odometer-correction", { odometer: 150000, reason: "Typed an extra digit" }))
  })
  it("lists earlier corrections", async () => {
    get.mockImplementation(() => ok([{ id: "c1", previousOdometer: 1500000, correctedOdometer: 150000, reason: "Typo", correctedAt: "2026-12-01T08:00:00Z" }]))
    perms = new Set(["FLEET_READ"])
    show()
    expect(await screen.findByLabelText("Odometer corrections")).toBeTruthy()
  })
})
