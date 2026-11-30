import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import PacksTab from "./PacksTab"
import { packBody, packProblem } from "./catalogue.logic"

const get = vi.fn(), post = vi.fn(), del = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: vi.fn(), delete: (...a: unknown[]) => del(...a) } }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
beforeEach(() => { get.mockReset(); post.mockReset(); del.mockReset(); get.mockResolvedValue({ data: { data: [{ id: "p1", name: "Box", quantity: 12, price: 120, ownPrice: false }] } }) })
afterEach(cleanup)

describe("pack sizes", () => {
  it("checks the form like the server", () => {
    expect(packProblem("Box", "12", "")).toBeNull()
    expect(packProblem("", "12", "")).toContain("name")
    expect(packProblem("Box", "0", "")).toContain("more than 0")
    expect(packProblem("Box", "1.2345", "")).toContain("3 decimals")
    expect(packProblem("Box", "12", "-1")).toContain("negative")
    expect(packProblem("Box", "12", "9.999")).toContain("2 decimals")
    expect(packBody(" Box ", "12,5", "")).toEqual({ name: "Box", quantity: 12.5, price: undefined })
  })

  it("lists, adds and removes packs", async () => {
    post.mockResolvedValue({ data: { data: {} } }); del.mockResolvedValue({ data: {} })
    wrap(<PacksTab itemId="i1" unit="each" canWrite canPrice />)
    expect(await screen.findByText("Box")).toBeTruthy()
    expect(screen.getByText(/12 each · R 120.00 \(calculated\)/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Pack name"), { target: { value: "Case" } })
    fireEvent.change(screen.getByLabelText("Quantity in pack"), { target: { value: "48" } })
    fireEvent.click(screen.getByText("Add pack"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/catalogue/items/i1/packs", { name: "Case", quantity: 48, price: undefined }))
    fireEvent.click(screen.getByLabelText("Remove Box"))
    await waitFor(() => expect(del).toHaveBeenCalledWith("/api/v1/catalogue/items/i1/packs/p1"))
  })

  it("does not send a bad pack", async () => {
    wrap(<PacksTab itemId="i1" unit="each" canWrite canPrice={false} />)
    await screen.findByText("Box")
    fireEvent.click(screen.getByText("Add pack"))
    expect(await screen.findByText(/Give the pack a name/)).toBeTruthy()
    expect(post).not.toHaveBeenCalled()
    expect(screen.queryByLabelText("Pack price")).toBeNull()
  })

  it("is read-only without write permission", async () => {
    wrap(<PacksTab itemId="i1" unit="each" canWrite={false} canPrice={false} />)
    await screen.findByText("Box")
    expect(screen.queryByText("Add pack")).toBeNull()
  })
})
