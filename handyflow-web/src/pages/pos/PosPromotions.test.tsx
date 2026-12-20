import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import PosPromotions from "./PosPromotions"
import { apiClient } from "../../api/client"
import { useAuthStore } from "../../store/auth.store"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>
const as = (permissions: string[]) => useAuthStore.setState({ user: { permissions } as never })
const promo = (o: object = {}) => ({ id: "p1", name: "Summer", discountPct: 10, minQty: 1, allItems: true, items: [], startsOn: "2026-12-01", endsOn: "2026-12-31", active: true, runningToday: true, ...o })

describe("promotions", () => {
  beforeEach(() => { get.mockReset(); post.mockReset(); get.mockResolvedValue({ data: { data: [promo()] } }) })
  afterEach(cleanup)

  it("lists promotions and marks the one running today", async () => {
    as(["POS_MANAGE"])
    render(<PosPromotions />)
    expect(await screen.findByText(/Summer \(running today\)/)).toBeTruthy()
    expect(screen.getByText("10%")).toBeTruthy()
  })

  it("saves a new promotion for all items", async () => {
    as(["POS_MANAGE"]); post.mockResolvedValue({ data: { data: promo() } })
    render(<PosPromotions />)
    await screen.findByText(/Summer/)
    fireEvent.change(screen.getByLabelText("Promotion name"), { target: { value: "Boxing" } })
    fireEvent.change(screen.getByLabelText("Percent off"), { target: { value: "15" } })
    fireEvent.click(screen.getByText("Save promotion"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/pos/promotions", expect.objectContaining({ name: "Boxing", discountPct: 15, allItems: true, items: [] })))
  })

  it("stops a promotion", async () => {
    as(["POS_MANAGE"]); post.mockResolvedValue({ data: { data: promo({ active: false }) } })
    render(<PosPromotions />)
    fireEvent.click(await screen.findByText("Stop"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/pos/promotions/p1/stop", {}))
  })

  it("shows the server's reason when a save is refused", async () => {
    as(["POS_MANAGE"]); post.mockRejectedValue({ response: { data: { message: "The discount must be more than 0% and at most 90%" } } })
    render(<PosPromotions />)
    await screen.findByText(/Summer/)
    fireEvent.change(screen.getByLabelText("Promotion name"), { target: { value: "X" } })
    fireEvent.change(screen.getByLabelText("Percent off"), { target: { value: "95" } })
    fireEvent.click(screen.getByText("Save promotion"))
    expect(await screen.findByText(/at most 90%/)).toBeTruthy()
  })

  it("gives a cashier the list but no way to change it", async () => {
    as(["POS_SELL", "POS_READ"])
    render(<PosPromotions />)
    await screen.findByText(/Summer/)
    expect(screen.queryByText("Save promotion")).toBeNull()
    expect(screen.queryByText("Stop")).toBeNull()
  })
})
