// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import WhseLotTrace from "./WhseLotTrace"

const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a) } }))

const trace = (over: Record<string, unknown> = {}) => ({
  lot: { id: "l1", clientName: "Acme", sku: "SKU1", description: "Syrup", lotNumber: "LOT-9", expiryDate: "2027-01-31", blocked: true, blockedReason: "supplier recall" },
  summary: { received: 100, returnedIn: 0, shipped: 30, otherNet: 0, onHandNow: 70, allocatedNow: 0, ledgerBalances: true },
  positions: [{ inventoryId: "p1", locationCode: "A-01", status: "AVAILABLE", qtyOnHand: 70, qtyAllocated: 0 }],
  movements: [{ at: "2026-12-03T08:00:00Z", type: "RECEIPT", qtyChange: 100, status: "AVAILABLE", referenceNumber: "ASN-7", locationCode: "A-01" },
    { at: "2026-12-13T08:00:00Z", type: "PICK", qtyChange: -30, status: "AVAILABLE", referenceNumber: "ORD-1", locationCode: "A-01" }],
  orders: [{ orderId: "o1", orderReference: "ORD-1", shipToName: "Pharmacy One", orderStatus: "SHIPPED", shippedDate: "2026-12-10", carrier: "CourierX", trackingNumber: "TRK1", allocationStatus: "SHIPPED", qty: 30, locationCode: "A-01" }],
  truncated: false, ...over,
})
const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><WhseLotTrace lotId="l1" lotNumber="LOT-9" onClose={() => {}} /></QueryClientProvider>)

beforeEach(() => { get.mockReset() })
afterEach(cleanup)

describe("lot trace", () => {
  it("shows the customers the lot went to, where it is now and every movement", async () => {
    get.mockResolvedValue({ data: trace() })
    wrap()
    await waitFor(() => expect(screen.getByText(/Pharmacy One/)).toBeTruthy())
    expect(get).toHaveBeenCalledWith("/api/v1/warehousing/lots/l1/trace")
    expect(screen.getByText(/supplier recall/)).toBeTruthy()
    expect(screen.getByText(/ASN-7/)).toBeTruthy()
    expect(screen.getByText(/A-01 · AVAILABLE/)).toBeTruthy()
    expect(screen.queryByRole("alert")).toBeNull()
  })

  it("warns when the movements do not add up to what is on hand", async () => {
    get.mockResolvedValue({ data: trace({ summary: { received: 100, returnedIn: 0, shipped: 30, otherNet: 0, onHandNow: 65, allocatedNow: 0, ledgerBalances: false } }) })
    wrap()
    expect((await screen.findByRole("alert")).textContent).toMatch(/do not add up/)
  })

  it("warns when the history is cut short", async () => {
    get.mockResolvedValue({ data: trace({ truncated: true }) })
    wrap()
    expect((await screen.findByRole("alert")).textContent).toMatch(/cut short/)
  })

  it("says so when no order has held the lot", async () => {
    get.mockResolvedValue({ data: trace({ orders: [] }) })
    wrap()
    expect(await screen.findByText(/No order has held stock of this lot/)).toBeTruthy()
  })

  it("says so when the trace cannot be loaded", async () => {
    get.mockRejectedValue(new Error("x"))
    wrap()
    expect((await screen.findByRole("alert")).textContent).toMatch(/could not be loaded/)
  })

  it("offers the CSV download once the trace is loaded", async () => {
    get.mockResolvedValue({ data: trace() })
    wrap()
    expect(screen.queryByText("Download CSV")).toBeNull()
    expect(await screen.findByText("Download CSV")).toBeTruthy()
  })
})
