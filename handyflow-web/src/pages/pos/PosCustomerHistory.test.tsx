import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup, waitFor, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import PosCustomerHistory from "./PosCustomerHistory"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>

const history = (over = {}) => ({
  customerId: "c1", salesCount: 2, salesTotal: 500, refundsCount: 1, refundsTotal: 115, netTotal: 385, lastPurchaseAt: "2026-12-10T08:00:00Z",
  rows: [
    { id: "t2", transactionNumber: "R-2", createdAt: "2026-12-10T08:00:00Z", kind: "REFUND", status: "COMPLETED", totalAmount: 115, paymentMethod: "CARD", items: "Bolts" },
    { id: "t1", transactionNumber: "S-1", createdAt: "2026-12-09T08:00:00Z", kind: "SALE", status: "COMPLETED", totalAmount: 230, paymentMethod: "CARD", items: "Bolts, Nuts" },
  ],
  totalRows: 25, page: 0, size: 20, ...over,
})

function show(onClose = () => {}) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><PosCustomerHistory customerId="c1" name="Smith Hardware" onClose={onClose} /></QueryClientProvider>)
}

describe("PosCustomerHistory", () => {
  beforeEach(() => { get.mockReset(); get.mockResolvedValue({ data: { data: history() } }) })
  afterEach(cleanup)

  it("shows the totals line and the rows, with refunds as money back", async () => {
    show()
    await waitFor(() => expect(screen.getByText(/2 sales, 1 refund/)).toBeTruthy())
    expect(get).toHaveBeenCalledWith("/api/v1/pos/customers/c1/purchases", { params: { page: 0, size: 20 } })
    expect(screen.getByText("R-2 (refund)")).toBeTruthy()
    expect(screen.getByText("Bolts, Nuts")).toBeTruthy()
    expect(screen.getAllByRole("row").some((r) => /-.*115/.test((r.textContent ?? "").replace(/\s/g, "")))).toBe(true)
  })

  it("pages to older rows", async () => {
    show()
    await waitFor(() => screen.getByText("S-1"))
    fireEvent.click(screen.getByText("Older"))
    await waitFor(() => expect(get).toHaveBeenLastCalledWith("/api/v1/pos/customers/c1/purchases", { params: { page: 1, size: 20 } }))
  })

  it("says so when there is nothing yet", async () => {
    get.mockResolvedValue({ data: { data: history({ rows: [], totalRows: 0, salesCount: 0, refundsCount: 0, netTotal: 0, lastPurchaseAt: null }) } })
    show()
    await waitFor(() => expect(screen.getByText(/No purchases recorded/)).toBeTruthy())
  })

  it("explains a refusal instead of failing silently", async () => {
    get.mockRejectedValue({ response: { status: 403 } })
    show()
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/could not be loaded/))
  })

  it("closes", async () => {
    const onClose = vi.fn()
    show(onClose)
    fireEvent.click(screen.getByLabelText("Close history"))
    expect(onClose).toHaveBeenCalled()
  })
})
