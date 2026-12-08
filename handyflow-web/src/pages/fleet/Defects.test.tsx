import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import DefectsTab from "./DefectsTab"
import { blocksVehicle, noteProblem, sortDefects, workOrderFromDefect, NEXT_STATUSES } from "./defects.logic"

const get = vi.fn(), post = vi.fn(), patch = vi.fn()
type Args = unknown[]
let perms = new Set<string>()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: Args) => get(...a), post: (...a: Args) => post(...a), patch: (...a: Args) => patch(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })
const defect = (o: object) => ({ id: "d1", vehicleId: "v1", registration: "JK17LPGP", source: "INSPECTION", title: "Tyres — tread depth", description: "0.8 mm", severity: "CRITICAL", status: "OPEN", createdAt: "2026-12-01T05:58:00Z", resolvedAt: null, resolutionNote: null, ...o })
const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><DefectsTab /></QueryClientProvider>)

beforeEach(() => {
  perms = new Set(["FLEET_READ", "FLEET_MANAGE"]); get.mockReset(); post.mockReset(); patch.mockReset()
  get.mockImplementation((url: string) => url.includes("/vehicles") ? ok({ content: [{ id: "v1", registration: "JK17LPGP" }] })
    : ok({ content: [defect({}), defect({ id: "d2", title: "Tail-lamp", severity: "LOW" })] }))
  post.mockResolvedValue({ data: { data: {} } }); patch.mockResolvedValue({ data: { data: {} } })
})
afterEach(cleanup)

describe("defect rules", () => {
  it("only an open or in-progress safety defect holds a vehicle", () => {
    expect(blocksVehicle({ severity: "CRITICAL", status: "OPEN" })).toBe(true)
    expect(blocksVehicle({ severity: "CRITICAL", status: "IN_PROGRESS" })).toBe(true)
    expect(blocksVehicle({ severity: "CRITICAL", status: "RESOLVED" })).toBe(false)
    expect(blocksVehicle({ severity: "CRITICAL", status: "DISMISSED" })).toBe(false)
    expect(blocksVehicle({ severity: "HIGH", status: "OPEN" })).toBe(false)
  })
  it("resolving or dismissing needs a note", () => {
    expect(noteProblem("RESOLVED", " ")).toMatch(/what was done/i)
    expect(noteProblem("DISMISSED", "ok")).toMatch(/who confirmed/i)
    expect(noteProblem("DISMISSED", "Foreman J. van Wyk confirmed cosmetic")).toBeNull()
    expect(noteProblem("IN_PROGRESS", "")).toBeNull()
  })
  it("offers the same moves as the server", () => {
    expect(NEXT_STATUSES.RESOLVED).toEqual(["OPEN"])
    expect(NEXT_STATUSES.OPEN).toContain("DISMISSED")
  })
  it("lists safety defects first", () => {
    const rows = sortDefects([defect({ id: "a", severity: "LOW" }), defect({ id: "b", severity: "CRITICAL" }), defect({ id: "c", severity: "HIGH" })] as never)
    expect(rows.map(r => r.id)).toEqual(["b", "c", "a"])
  })
  it("a work order from a safety defect also marks the vehicle off road", () => {
    const b = workOrderFromDefect({ vehicleId: "v1", id: "d1", severity: "CRITICAL" })
    expect(b).toMatchObject({ vehicleId: "v1", issueId: "d1", type: "REPAIR" })
    expect(b.vehicleOffRoadFrom).toBeTruthy()
    expect(workOrderFromDefect({ vehicleId: "v1", id: "d1", severity: "LOW" }).vehicleOffRoadFrom).toBeNull()
  })
})

describe("Defects screen", () => {
  it("shows a held-off-road notice and the defect", async () => {
    show()
    expect(await screen.findByText(/held off the road by a safety defect/)).toBeTruthy()
    expect(screen.getByLabelText("Tyres — tread depth")).toBeTruthy()
  })
  it("creates a work order from the defect", async () => {
    show()
    const row = await screen.findByLabelText("Tyres — tread depth")
    fireEvent.click(row.querySelector("button")!)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/work-orders", expect.objectContaining({ issueId: "d1", type: "REPAIR" })))
  })
  it("will not dismiss without a note, then sends it with one", async () => {
    show()
    await screen.findByLabelText("Tyres — tread depth")
    fireEvent.change(screen.getAllByLabelText(/Move Tyres/)[0], { target: { value: "DISMISSED" } })
    const save = screen.getByRole("button", { name: "Save" }) as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Note"), { target: { value: "Foreman confirmed cosmetic only" } })
    fireEvent.click(save)
    await waitFor(() => expect(patch).toHaveBeenCalledWith("/api/v1/fleet/issues/d1/status", { status: "DISMISSED", note: "Foreman confirmed cosmetic only" }))
  })
  it("hides actions without manage permission", async () => {
    perms = new Set(["FLEET_READ"])
    show()
    await screen.findByLabelText("Tyres — tread depth")
    expect(screen.queryByText("Create work order")).toBeNull()
    expect(screen.queryByText("Report a defect")).toBeNull()
  })
})
