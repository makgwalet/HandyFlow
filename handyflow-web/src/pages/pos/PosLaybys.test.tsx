import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import PosLaybys from "./PosLaybys"
import { apiClient } from "../../api/client"
import { useAuthStore } from "../../store/auth.store"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }))
vi.mock("./PosCustomerPicker", () => ({
  default: ({ onPick }: { onPick: (c: unknown) => void }) => <button type="button" onClick={() => onPick({ id: "c1", name: "Bob", blocked: false })}>Pick Bob</button>,
}))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>
const as = (permissions: string[]) => useAuthStore.setState({ user: { permissions } as never })
const row = (o: object = {}) => ({ id: "l1", number: "LB00001", customerName: "Bob", status: "ACTIVE", total: 1000, paid: 100, balance: 900, dueDate: "2027-06-20", overdue: false, ...o })
const detail = (r = row(), o: object = {}) => ({ row: r, lines: [{ name: "Sofa", qty: 1, unitPrice: 1000, lineTotal: 1000 }], payments: [{ kind: "PAYMENT", method: "CASH", amount: 100, at: "2026-12-20T08:00:00Z" }], ...o })
const settings = (enabled = true) => ({ enabled, cancelFeePct: 10, cancelFeeMin: 50, maxMonths: 6, minDepositPct: 10 })
const load = (enabled = true, rows = [row()]) => get.mockImplementation((url: string) => {
  if (url.endsWith("/settings")) return Promise.resolve({ data: { data: settings(enabled) } })
  if (url === "/api/v1/pos/laybys") return Promise.resolve({ data: { data: rows } })
  if (url.startsWith("/api/v1/pos/laybys/")) return Promise.resolve({ data: { data: detail() } })
  if (url === "/api/v1/catalogue/items") return Promise.resolve({ data: [{ id: "i1", name: "Sofa" }] })
  return Promise.reject(new Error(url))
})

describe("laybys", () => {
  beforeEach(() => { get.mockReset(); post.mockReset() })
  afterEach(cleanup)

  it("lists laybys and marks the overdue ones", async () => {
    as(["POS_SELL"]); load(true, [row({ overdue: true })])
    render(<PosLaybys />)
    expect(await screen.findByText("LB00001")).toBeTruthy()
    expect(screen.getByText(/overdue/)).toBeTruthy()
  })

  it("says layby is off when it is", async () => {
    as(["POS_SELL"]); load(false, [])
    render(<PosLaybys />)
    expect(await screen.findByText(/switched off/)).toBeTruthy()
    expect(screen.queryByText("Start a layby")).toBeNull()
  })

  it("takes a payment on an open layby", async () => {
    as(["POS_SELL"]); load()
    post.mockResolvedValueOnce({ data: { data: detail(row({ paid: 400, balance: 600 })) } })
    render(<PosLaybys />)
    fireEvent.click(await screen.findByLabelText("Open LB00001"))
    fireEvent.change(await screen.findByLabelText("Payment amount"), { target: { value: "300" } })
    fireEvent.click(screen.getByText("Take payment"))
    expect(await screen.findByText("Payment recorded")).toBeTruthy()
    expect(post.mock.calls[0][0]).toBe("/api/v1/pos/laybys/l1/payments")
    expect(post.mock.calls[0][1]).toEqual({ amount: 300, method: "CASH", reference: null })
  })

  it("offers hand-over only when fully paid, and cancel only to managers", async () => {
    as(["POS_SELL"]); load()
    get.mockImplementation((url: string) => url.endsWith("/settings") ? Promise.resolve({ data: { data: settings() } })
      : url === "/api/v1/pos/laybys" ? Promise.resolve({ data: { data: [row({ paid: 1000, balance: 0 })] } })
      : Promise.resolve({ data: { data: detail(row({ paid: 1000, balance: 0 })) } }))
    render(<PosLaybys />)
    fireEvent.click(await screen.findByLabelText("Open LB00001"))
    expect(await screen.findByText("Hand over (collect)")).toBeTruthy()
    expect(screen.queryByText("Cancel layby")).toBeNull()
    expect(screen.queryByText("Take payment")).toBeNull()
  })

  it("lets a manager cancel with a reason and refund method", async () => {
    as(["POS_MANAGE"]); load()
    post.mockResolvedValueOnce({ data: { data: detail(row({ status: "CANCELLED" }), { cancelReason: "Changed mind", cancelFee: 100, refundAmount: 0 }) } })
    render(<PosLaybys />)
    fireEvent.click(await screen.findByLabelText("Open LB00001"))
    fireEvent.change(await screen.findByLabelText("Cancel reason"), { target: { value: "Changed mind" } })
    fireEvent.click(screen.getByText("Cancel layby"))
    expect(await screen.findByText("Layby cancelled")).toBeTruthy()
    expect(post.mock.calls[0][1]).toEqual({ reason: "Changed mind", refundMethod: "CASH", refundReference: null })
  })

  it("starts a layby with a picked customer and item", async () => {
    as(["POS_SELL"]); load()
    post.mockResolvedValueOnce({ data: { data: detail() } })
    render(<PosLaybys />)
    fireEvent.click(await screen.findByText("Start a layby"))
    fireEvent.click(screen.getByText("Pick Bob"))
    fireEvent.change(screen.getByLabelText("Find item"), { target: { value: "Sof" } })
    fireEvent.click(await screen.findByRole("button", { name: "Sofa" }))
    fireEvent.change(screen.getByLabelText("Deposit"), { target: { value: "100" } })
    fireEvent.click(screen.getByText("Start layby"))
    await waitFor(() => expect(post).toHaveBeenCalled())
    expect(post.mock.calls[0][0]).toBe("/api/v1/pos/laybys")
    expect(post.mock.calls[0][1]).toMatchObject({ customerId: "c1", items: [{ catalogueItemId: "i1", qty: 1 }], deposit: 100, method: "CASH" })
  })

  it("will not start without a customer", async () => {
    as(["POS_SELL"]); load()
    render(<PosLaybys />)
    fireEvent.click(await screen.findByText("Start a layby"))
    fireEvent.click(screen.getByText("Start layby"))
    expect((await screen.findByRole("alert")).textContent).toContain("needs a customer")
    expect(post).not.toHaveBeenCalled()
  })

  it("shows the settings box only to administrators", async () => {
    as(["POS_ADMIN"]); load()
    render(<PosLaybys />)
    expect(await screen.findByText("Layby settings")).toBeTruthy()
    cleanup(); as(["POS_MANAGE"]); load()
    render(<PosLaybys />)
    await screen.findByText("LB00001")
    expect(screen.queryByText("Layby settings")).toBeNull()
  })
})
