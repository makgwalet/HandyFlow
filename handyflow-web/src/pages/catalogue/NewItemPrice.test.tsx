import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import ItemsPanel, { lockedPriceNote } from "./ItemsPanel"

const get = vi.fn()
let perms = new Set<string>()
let approval = true
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: vi.fn(), put: vi.fn(), delete: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: (list: string[]) => list.some(p => perms.has(p)) }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

beforeEach(() => {
  get.mockReset()
  get.mockImplementation((url: string) => {
    if (url.endsWith("/settings")) return ok({ priceApprovalRequired: approval })
    if (url.includes("/items/search")) return ok({ content: [], totalElements: 0, totalPages: 0, number: 0, size: 25 })
    if (url.endsWith("/units")) return ok([{ id: "u1", code: "each", name: "Each", kind: "COUNT", decimals: 0, active: true, itemCount: 0 }])
    return ok([])
  })
})
afterEach(cleanup)

describe("price on a new item when price changes need approval", () => {
  it("explains the lock differently for a new and an existing item", () => {
    expect(lockedPriceNote(true)).toMatch(/Use Pricing/)
    expect(lockedPriceNote(false)).toMatch(/0\.00/)
  })
  it("locks the price at 0.00 for someone who may not change prices", async () => {
    perms = new Set(["CATALOGUE_WRITE"]); approval = true
    wrap(<ItemsPanel />)
    fireEvent.click(await screen.findByRole("button", { name: /Add item/ }))
    const price = (await screen.findByLabelText(/Default price/)) as HTMLInputElement
    await waitFor(() => expect(price.value).toBe("0.00"))
    expect(price.readOnly).toBe(true)
  })
  it("leaves the price open for someone who may change prices", async () => {
    perms = new Set(["CATALOGUE_WRITE", "CATALOGUE_PRICE_WRITE", "CATALOGUE_PRICE_READ"]); approval = true
    wrap(<ItemsPanel />)
    fireEvent.click(await screen.findByRole("button", { name: /Add item/ }))
    const price = (await screen.findByLabelText(/Default price/)) as HTMLInputElement
    await waitFor(() => expect(get).toHaveBeenCalledWith(expect.stringContaining("/settings")))
    expect(price.readOnly).toBe(false)
  })
  it("leaves the price open when approval is off", async () => {
    perms = new Set(["CATALOGUE_WRITE"]); approval = false
    wrap(<ItemsPanel />)
    fireEvent.click(await screen.findByRole("button", { name: /Add item/ }))
    const price = (await screen.findByLabelText(/Default price/)) as HTMLInputElement
    await waitFor(() => expect(get).toHaveBeenCalledWith(expect.stringContaining("/settings")))
    expect(price.readOnly).toBe(false)
  })
})
