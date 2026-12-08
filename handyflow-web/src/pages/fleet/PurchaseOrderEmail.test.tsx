import { describe, it, expect, vi, afterEach, beforeEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import WorkOrdersTab from "./WorkOrdersTab"

const get = vi.fn(), post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: vi.fn(), delete: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })
const o = { id: "1", referenceNumber: "WO-2026-0001", vehicleId: "v1", registration: "CA 1", type: "REPAIR", title: "Tyres", priority: "HIGH", status: "APPROVED", assignedTechnicianName: null, supplier: "Germiston Truck & Tyre CC", quotedAmount: 100, actualTotal: 0, scheduledFor: null }
const detail = { summary: o, approvedAt: "2026-12-01T08:00:00Z", description: null, rejectionReason: null, holdReason: null, lines: [], labourTotal: 0, partsTotal: 0, subletTotal: 0, otherTotal: 0, varianceToQuote: null, overQuote: false, downtimeHours: null, downtimeOngoing: false, attachments: [] }

beforeEach(() => {
  get.mockReset(); post.mockReset(); post.mockResolvedValue({ data: { data: null } })
  get.mockImplementation((u?: string) => {
    const url = String(u ?? "")
    if (url.endsWith("/work-orders/1")) return ok(detail)
    if (url.includes("/work-orders")) return ok({ content: [o], totalElements: 1, totalPages: 1 })
    return ok({ content: [], totalElements: 0, totalPages: 0 })
  })
})
afterEach(cleanup)

const open = async () => {
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><WorkOrdersTab /></QueryClientProvider>)
  fireEvent.click(await screen.findByRole("button", { name: "Open" }))
  fireEvent.click(await screen.findByText("Email purchase order"))
}

describe("email purchase order", () => {
  it("sends the address typed and says it was queued", async () => {
    await open()
    fireEvent.change(screen.getByLabelText("Workshop email"), { target: { value: "orders@workshop.co.za" } })
    fireEvent.click(screen.getByText("Send"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/work-orders/1/purchase-order/email", { to: "orders@workshop.co.za" }))
    expect(await screen.findByText("Purchase order queued for orders@workshop.co.za.")).toBeTruthy()
  })
  it("will not send without an address", async () => {
    await open()
    expect((screen.getByText("Send") as HTMLButtonElement).disabled).toBe(true)
  })
})
