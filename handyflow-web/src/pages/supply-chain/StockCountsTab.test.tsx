import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { StockCountsTab } from "./StockCountsTab"

const get = vi.fn(); const post = vi.fn(); const put = vi.fn()
let perms: string[] = []
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: (...a: unknown[]) => put(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: (ps: string[]) => ps.some((p) => perms.includes(p)) }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })}>{ui}</QueryClientProvider>)

const line = (over = {}) => ({ id: "l1", countId: "k1", inventoryId: "i1", catalogueItemId: "c1", expectedQty: 10, countedQty: null, varianceQty: null, unitCost: 100,
  varianceAmount: null, reasonCode: null, status: "COUNTED", reviewReasons: null, reviewedByName: null, reviewedAt: null, reviewNote: null, applied: false, ...over })
const count = (over = {}, lines = [line()]) => ({ id: "k1", countNumber: "CNT-000001", locationId: "loc", status: "DRAFT", blind: false, notes: null, createdByName: "Sam",
  createdAt: "2026-12-17T08:00:00Z", submittedAt: null, closedAt: null, expectedHidden: false, lines, ...over })
const routes = (c: unknown) => (url: string) => {
  if (url.endsWith("/locations")) return ok([{ id: "loc", name: "Main store" }])
  if (url.endsWith("/catalogue/items")) return ok([{ id: "c1", name: "Mug" }])
  if (url.endsWith("/stock-counts")) return ok([{ id: "k1", countNumber: "CNT-000001", locationId: "loc", status: "DRAFT", blind: false, createdAt: "2026-12-17T08:00:00Z", submittedAt: null }])
  if (url.endsWith("/stock-counts/k1")) return ok(c)
  return ok([])
}

beforeEach(() => { get.mockReset(); post.mockReset(); put.mockReset(); perms = ["SCM_COUNT"] })
afterEach(cleanup)

describe("StockCountsTab", () => {
  it("shows the expected quantity to a sighted counter and asks for a reason only when the count differs", async () => {
    get.mockImplementation(routes(count()))
    wrap(<StockCountsTab />)
    fireEvent.click(await screen.findByText("Open"))
    const box = await screen.findByLabelText("Counted Mug")
    expect(screen.getByText("Expected")).toBeTruthy()
    expect(screen.queryByLabelText("Reason Mug")).toBeNull()
    fireEvent.change(box, { target: { value: "8" } })
    expect(screen.getByLabelText("Reason Mug")).toBeTruthy()
  })

  it("shows a blind counter no expected quantity, difference, value, reason or verdict, and never asks for a reason", async () => {
    get.mockImplementation(routes(count({ blind: true, expectedHidden: true }, [line({ expectedQty: null })])))
    wrap(<StockCountsTab />)
    fireEvent.click(await screen.findByText("Open"))
    const box = await screen.findByLabelText("Counted Mug")
    expect(screen.queryByText("Expected")).toBeNull()
    expect(screen.queryByText("Difference")).toBeNull()
    fireEvent.change(box, { target: { value: "3" } })
    expect(screen.queryByLabelText("Reason Mug")).toBeNull()
  })

  it("will not submit until every item is counted, then saves the counts and submits", async () => {
    get.mockImplementation(routes(count()))
    put.mockResolvedValue({ data: {} }); post.mockResolvedValue({ data: { data: count({ status: "CLOSED" }) } })
    wrap(<StockCountsTab />)
    fireEvent.click(await screen.findByText("Open"))
    const box = await screen.findByLabelText("Counted Mug")
    expect((screen.getByText("Submit") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(box, { target: { value: "10" } })
    await waitFor(() => expect((screen.getByText("Submit") as HTMLButtonElement).disabled).toBe(false))
    fireEvent.click(screen.getByText("Submit"))
    await waitFor(() => expect(post).toHaveBeenCalled())
    expect(put.mock.calls[0][0]).toBe("/api/v1/supply-chain/stock-counts/k1/counts")
    expect(put.mock.calls[0][1]).toEqual({ entries: [{ lineId: "l1", countedQty: 10, reasonCode: null }] })
    expect(post.mock.calls[0][0]).toBe("/api/v1/supply-chain/stock-counts/k1/submit")
  })

  it("shows the manager lists only to someone who can approve, and lets them approve a waiting line", async () => {
    perms = ["SCM_VARIANCE_APPROVE"]
    const waiting = line({ status: "NEEDS_REVIEW", countedQty: 5, varianceQty: -5, varianceAmount: -500, reviewReasons: "HIGH_VALUE", reasonCode: "MISCOUNT" })
    get.mockImplementation((url: string) => url.endsWith("/stock-counts/review") ? ok([waiting]) : routes(count({ status: "SUBMITTED" }, [waiting]))(url))
    post.mockResolvedValue({ data: { data: count({ status: "CLOSED" }, [{ ...waiting, status: "APPROVED" }]) } })
    wrap(<StockCountsTab />)
    expect(screen.queryByText("New count")).toBeNull()
    fireEvent.click(await screen.findByText("Waiting for a manager"))
    expect(await screen.findByText(/high value/)).toBeTruthy()
    fireEvent.click(screen.getByText("Open count"))
    fireEvent.click(await screen.findByText("Approve"))
    await waitFor(() => expect(post.mock.calls[0][0]).toBe("/api/v1/supply-chain/stock-counts/lines/l1/approve"))
  })

  it("shows no manager lists to a counter", async () => {
    get.mockImplementation(routes(count()))
    wrap(<StockCountsTab />)
    await screen.findByText("New count")
    expect(screen.queryByText("Waiting for a manager")).toBeNull()
    expect(screen.queryByText("To investigate")).toBeNull()
  })

  it("shows the server's reason when a submit is refused", async () => {
    get.mockImplementation(routes(count({}, [line({ countedQty: 8, reasonCode: "MISCOUNT" })])))
    post.mockRejectedValue(Object.assign(new Error("x"), { response: { data: { message: "Stock has moved since this was counted. Count this item again." } } }))
    wrap(<StockCountsTab />)
    fireEvent.click(await screen.findByText("Open"))
    await screen.findByLabelText("Counted Mug")
    fireEvent.click(screen.getByText("Submit"))
    expect((await screen.findByText(/Count this item again/)).textContent).toMatch(/Stock has moved/)
  })
})
