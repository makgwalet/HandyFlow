import { describe, it, expect, vi, afterEach, beforeEach } from "vitest"
import { render, screen, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import WorkOrdersTab from "./WorkOrdersTab"

const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: vi.fn(), put: vi.fn(), delete: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })
const order = (id: string, status: string, supplier: string | null) => ({ id, referenceNumber: "WO-" + id, vehicleId: "v1", registration: "CA 1", type: "REPAIR", title: "Tyres", priority: "HIGH", status, assignedTechnicianName: null, supplier, quotedAmount: 100, actualTotal: 0, scheduledFor: null })
const detail = (o: ReturnType<typeof order>) => ({ summary: o, description: null, rejectionReason: null, holdReason: null, lines: [], labourTotal: 0, partsTotal: 0, subletTotal: 0, otherTotal: 0, varianceToQuote: null, overQuote: false, downtimeHours: null, downtimeOngoing: false, attachments: [] })

function open(o: ReturnType<typeof order>) {
  get.mockImplementation((u?: string) => {
    const url = String(u ?? "")
    if (url.endsWith(`/work-orders/${o.id}`)) return ok(detail(o))
    if (url.includes("/work-orders")) return ok({ content: [o], totalElements: 1, totalPages: 1 })
    return ok({ content: [], totalElements: 0, totalPages: 0 })
  })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><WorkOrdersTab /></QueryClientProvider>)
}

beforeEach(() => get.mockReset())
afterEach(cleanup)

describe("purchase order button", () => {
  it("shows for an approved order with a supplier", async () => {
    open(order("1", "APPROVED", "Germiston Truck & Tyre CC"))
    fireEvent.click(await screen.findByRole("button", { name: "Open" }))
    expect(await screen.findByText("Job card PDF")).toBeTruthy()
    expect(await screen.findByText("Purchase order PDF")).toBeTruthy()
  })
  it("is hidden when there is no supplier or the order is not approved yet", async () => {
    open(order("2", "QUOTED", "Germiston Truck & Tyre CC"))
    fireEvent.click(await screen.findByRole("button", { name: "Open" }))
    expect(await screen.findByText("Job card PDF")).toBeTruthy()
    expect(screen.queryByText("Purchase order PDF")).toBeNull()
  })
})
