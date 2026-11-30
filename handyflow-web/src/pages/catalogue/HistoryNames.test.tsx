import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import ItemsPanel from "./ItemsPanel"
import { byLine } from "./catalogue.logic"

const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: vi.fn(), put: vi.fn(), delete: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: () => true }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })
const item = { id: "i1", name: "Cement 50kg", description: null, sku: "CEM-50", barcode: null, brand: null, itemType: "PRODUCT", status: "ACTIVE", statusReason: null, statusChangedAt: null,
  unit: "each", defaultPrice: 120, vatRate: 15, vatExempt: false, categoryId: null, categoryName: null, costPrice: 80, marginPercent: 33.3, version: 1, createdAt: "2026-10-01T08:00:00Z", updatedAt: "2026-10-01T08:00:00Z" }

beforeEach(() => {
  get.mockReset()
  get.mockImplementation((url: string) => {
    if (url.endsWith("/history")) return ok({ content: [
      { id: "h1", action: "PRICE_CHANGED", detail: "price: 100.00 -> 120.00", actorId: "u1", actorName: "Thandi Dlamini", at: "2026-10-21T10:00:00Z" },
      { id: "h2", action: "CREATED", detail: null, actorId: "u2", actorName: null, at: "2026-10-01T10:00:00Z" },
    ], totalElements: 2 })
    if (url.includes("/items/search")) return ok({ content: [item], totalElements: 1, totalPages: 1, number: 0, size: 25 })
    if (url.endsWith("/settings")) return ok({ priceApprovalRequired: false })
    return ok([])
  })
})
afterEach(cleanup)

describe("history shows who did it", () => {
  it("words the byline", () => {
    expect(byLine({ actorName: "Thandi Dlamini" })).toBe("by Thandi Dlamini")
    expect(byLine({ actorName: " " })).toBe("")
    expect(byLine({ actorName: null })).toBe("")
    expect(byLine({})).toBe("")
  })
  it("shows the name where it is known and nothing where it is not", async () => {
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ItemsPanel /></QueryClientProvider>)
    fireEvent.click(await screen.findByRole("button", { name: /History of Cement/ }))
    expect(await screen.findByText(/by Thandi Dlamini/)).toBeTruthy()
    expect(screen.getByText("Created")).toBeTruthy()
    expect(screen.queryAllByText(/^by /).length).toBe(1)
  })
})
