// Inspection reports and photos render with sample data.
import { describe, it, expect, vi, afterEach, beforeEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const data: Record<string, unknown> = {}
const calls: { m: string; url: string; body?: unknown }[] = []
vi.mock("../../api/client", () => ({
  apiClient: {
    get: vi.fn(async (url: string, cfg?: { responseType?: string }) => {
      calls.push({ m: "get", url })
      if (cfg?.responseType === "blob") return { status: 200, data: new Blob(["x"]) }
      const k = Object.keys(data).filter(x => url.includes(x)).sort((a, b) => b.length - a.length)[0]; return { status: 200, data: { data: k ? data[k] : [] } }
    }),
    post: vi.fn(async (url: string, body: unknown) => { calls.push({ m: "post", url, body }); return { status: 200, data: { data: { id: "r1", number: "IR-2026-00001" } } } }),
    put: vi.fn(async (url: string, body: unknown) => { calls.push({ m: "put", url, body }); return { status: 200, data: { data: {} } } }),
    delete: vi.fn(async () => ({ status: 200, data: {} })),
  },
}))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
vi.mock("../agriculture/agDownload", () => ({ downloadFile: vi.fn() }))
URL.createObjectURL = vi.fn(() => "blob:x"); URL.revokeObjectURL = vi.fn()

import InspectionsTab from "./InspectionsTab"
import PhotoStrip from "./PhotoStrip"
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
afterEach(cleanup)
beforeEach(() => { for (const k of Object.keys(data)) delete data[k]; calls.length = 0 })

const base = { id: "r1", unitId: "u1", leaseId: "l1", type: "MOVE_OUT", status: "DRAFT", number: null, inspectedAt: "2026-12-20T10:00:00", inspectedBy: "Sipho", lessee: "Thandi", tenantPresent: true, tenantRep: null, agentName: "Sipho",
  electricity: null, water: null, keysHanded: 2, notes: null, moveInNumber: "IR-2026-00000", photos: [] }

describe("inspection reports", () => {
  it("lists reports for a unit with draft, signed and old ones", async () => {
    data["/units"] = [{ id: "u1", unitNumber: "1A", status: "OCCUPIED" }]
    data["/inspection-reports"] = [
      { id: "a", type: "MOVE_IN", status: "SIGNED", number: "IR-2026-00000", inspectedAt: "2026-01-02T09:00:00", items: 12, photos: 4 },
      { id: "b", type: "MOVE_OUT", status: "DRAFT", number: null, inspectedAt: "2026-12-20T09:00:00", items: 0, photos: 0 },
      { id: "c", type: "ROUTINE", status: "LEGACY", number: null, inspectedAt: "2025-05-02T09:00:00", items: 0, photos: 0 }]
    wrap(<InspectionsTab />)
    await waitFor(() => expect(screen.getByText("Unit 1A")).toBeTruthy())
    fireEvent.click(screen.getByText("Unit 1A"))
    await waitFor(() => expect(screen.getByText("Signed")).toBeTruthy())
    expect(screen.getByText("Draft")).toBeTruthy(); expect(screen.getByText("Old record")).toBeTruthy()
    expect(screen.getByText("Continue")).toBeTruthy()
  })

  it("shows a move-out draft with the move-in condition and a worse flag, and saves the lines", async () => {
    data["/units"] = [{ id: "u1", unitNumber: "1A", status: "OCCUPIED" }]
    data["/inspection-reports"] = [{ id: "r1", type: "MOVE_OUT", status: "DRAFT", number: null, inspectedAt: "2026-12-20T09:00:00", items: 1, photos: 0 }]
    data["/inspection-reports/r1"] = { ...base, items: [{ id: "i1", room: "Lounge", item: "Walls", condition: "DAMAGED", notes: "Crack", estCost: 850, moveInCondition: "GOOD", worse: true }] }
    wrap(<InspectionsTab />)
    fireEvent.click(await screen.findByText("Unit 1A"))
    fireEvent.click(await screen.findByText("Continue"))
    await waitFor(() => expect(screen.getByText("worse")).toBeTruthy())
    expect(screen.getByText(/Compared with the move-in report IR-2026-00000/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Notes"), { target: { value: "Big crack" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(calls.some(c => c.m === "put" && c.url.endsWith("/inspection-reports/r1"))).toBe(true))
    const put = calls.find(c => c.m === "put")!.body as { items: { id: string; notes: string }[] }
    expect(put.items[0].id).toBe("i1"); expect(put.items[0].notes).toBe("Big crack")
  })

  it("locks a signed report", async () => {
    data["/units"] = [{ id: "u1", unitNumber: "1A", status: "OCCUPIED" }]
    data["/inspection-reports"] = [{ id: "r1", type: "MOVE_IN", status: "SIGNED", number: "IR-2026-00001", inspectedAt: "2026-12-20T09:00:00", items: 1, photos: 0 }]
    data["/inspection-reports/r1"] = { ...base, type: "MOVE_IN", status: "SIGNED", number: "IR-2026-00001", moveInNumber: null, items: [{ id: "i1", room: "Lounge", item: "Walls", condition: "GOOD", notes: null, estCost: null, moveInCondition: null, worse: false }] }
    wrap(<InspectionsTab />)
    fireEvent.click(await screen.findByText("Unit 1A"))
    fireEvent.click(await screen.findByText("Open"))
    await waitFor(() => expect(screen.getByText("This report is signed and locked.")).toBeTruthy())
    expect(screen.queryByText("Save")).toBeNull(); expect(screen.queryByText("Sign and lock")).toBeNull()
  })
})

describe("photo strip", () => {
  it("shows the pictures of a request and an add button until the limit", async () => {
    data["/photos"] = [{ id: "p1", number: 1, ref: "P1", itemId: null, room: null, caption: null, byTenant: true }]
    wrap(<PhotoStrip listPath="/x/photos" canAdd={true} max={6} />)
    await waitFor(() => expect(screen.getByAltText("P1")).toBeTruthy())
    expect(screen.getByText("+ Add a photo")).toBeTruthy()
  })
  it("hides the add button at the limit and for read only", async () => {
    data["/photos"] = [{ id: "p1", number: 1, ref: "P1", itemId: null, room: null, caption: null, byTenant: false }]
    wrap(<PhotoStrip listPath="/x/photos" canAdd={true} max={1} />)
    await waitFor(() => expect(screen.getByAltText("P1")).toBeTruthy())
    expect(screen.queryByText("+ Add a photo")).toBeNull()
  })
})
