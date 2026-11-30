import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import DeletedItemsModal from "./DeletedItemsModal"

const get = vi.fn(), post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: vi.fn(), delete: vi.fn() } }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const item = { id: "i1", name: "Cement 50kg", sku: "CEM-50", variant: false, deletedAt: "2026-11-20T10:00:00Z" }
beforeEach(() => { get.mockReset(); post.mockReset() })
afterEach(cleanup)

describe("deleted items", () => {
  it("lists deleted items and restores one", async () => {
    get.mockResolvedValue({ data: { data: [item] } })
    post.mockResolvedValue({ data: { data: {} } })
    const restored = vi.fn()
    wrap(<DeletedItemsModal onClose={() => {}} onRestored={restored} />)
    expect(await screen.findByText("Cement 50kg")).toBeTruthy()
    fireEvent.click(screen.getByText("Restore"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/catalogue/items/i1/restore"))
    await waitFor(() => expect(restored).toHaveBeenCalled())
    await waitFor(() => expect(screen.queryByText("Cement 50kg")).toBeNull())
  })

  it("shows why an item cannot come back", async () => {
    get.mockResolvedValue({ data: { data: [item] } })
    post.mockRejectedValue({ response: { data: { message: "Another item now uses the SKU 'CEM-50'." } } })
    wrap(<DeletedItemsModal onClose={() => {}} onRestored={() => {}} />)
    fireEvent.click(await screen.findByText("Restore"))
    expect(await screen.findByText(/now uses the SKU/)).toBeTruthy()
    expect(screen.getByText("Cement 50kg")).toBeTruthy()
  })

  it("says so when nothing is deleted", async () => {
    get.mockResolvedValue({ data: { data: [] } })
    wrap(<DeletedItemsModal onClose={() => {}} onRestored={() => {}} />)
    expect(await screen.findByText("No deleted items.")).toBeTruthy()
  })
})
