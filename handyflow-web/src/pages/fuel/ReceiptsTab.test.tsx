import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import ReceiptsTab from "./ReceiptsTab"

const get = vi.fn(), post = vi.fn()
let can = true
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: () => can }))

const receipt = { id: "r1", tankId: "t1", litresReceived: 5000, pricePerLitre: 20, totalCost: 100000, receivedAt: "2026-11-01T08:00:00Z", reversedAt: null, freightAmount: null }
let history: any
let summary: any = null
function mount() { render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ReceiptsTab /></QueryClientProvider>) }

describe("ReceiptsTab late freight", () => {
  beforeEach(() => {
    get.mockReset(); post.mockReset(); can = true; summary = null
    history = { receiptId: "r1", freightTotal: null, landedPricePerLitre: 20, adjustments: [] }
    get.mockImplementation(async (u: string) => ({ data: { data: u.includes("/receipts/summary") ? summary : u.includes("/freight") ? history : u.includes("/tanks") ? [{ id: "t1", name: "Diesel 1", fuelType: "DIESEL" }] : { content: [receipt] } } }))
  })
  afterEach(cleanup)

  it("adds freight with a note and refreshes", async () => {
    post.mockResolvedValue({ data: { data: history } })
    mount()
    fireEvent.click(await screen.findByText("Freight"))
    fireEvent.change(await screen.findByLabelText(/Freight \(R\)/), { target: { value: "1500" } })
    fireEvent.change(screen.getByLabelText(/What it is for/), { target: { value: "Carrier invoice 1042" } })
    fireEvent.click(screen.getByText("Add freight"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fuel/receipts/r1/freight", { amount: 1500, note: "Carrier invoice 1042" }))
  })
  it("will not send without an amount or a note", async () => {
    mount()
    fireEvent.click(await screen.findByText("Freight"))
    fireEvent.click(await screen.findByText("Add freight"))
    expect(await screen.findByText(/more than zero/)).toBeTruthy()
    expect(post).not.toHaveBeenCalled()
  })
  it("shows earlier additions and what each did to the tank's cost", async () => {
    history = { ...history, freightTotal: 1000, adjustments: [{ id: "a1", amount: 1000, note: "Inv 7", litresInTank: 2000, absorbedAmount: 400, unabsorbedAmount: 600, costBefore: 20, costAfter: 20.2, createdAt: "2026-11-10T10:00:00Z" }] }
    mount()
    fireEvent.click(await screen.findByText("Freight"))
    expect(await screen.findByText(/belongs to fuel already sold/)).toBeTruthy()
  })
  it("hides Freight and Reverse from a user who cannot manage stock", async () => {
    can = false
    mount()
    await waitFor(() => expect(screen.getAllByText(/Reversed|Diesel 1/).length).toBeGreaterThan(0))
    await new Promise(r => setTimeout(r, 50)) // let the receipt rows render before asserting they have no buttons
    expect(screen.queryByText("Freight")).toBeNull()
    expect(screen.queryByText("Reverse")).toBeNull()
  })
  it("shows Reverse to a user who can", async () => {
    mount()
    expect(await screen.findByText("Reverse")).toBeTruthy()
  })
  it("takes the tile totals from the server and says when the list is shorter than the real count", async () => {
    summary = { count: 650, reversedCount: 3, litres: 3250000, cost: 65000000 }
    mount()
    expect(await screen.findByText(/650/)).toBeTruthy()
    expect(await screen.findByText(/Showing the latest 1 of 653 receipts/)).toBeTruthy()
  })
  it("asks the server for the whole month when a month is picked, for both the list and the totals", async () => {
    mount()
    await screen.findByText("Total litres")
    expect(get.mock.calls.some(c => String(c[0]).includes("/receipts?") && !String(c[0]).includes("month="))).toBe(true)
    const month = new Date(Date.now() - 0).toISOString().slice(0, 7)
    const label = new Date(month + "-01").toLocaleDateString("en-ZA", { month: "short", year: "numeric" })
    fireEvent.click(screen.getAllByText(label)[0])
    await waitFor(() => expect(get.mock.calls.some(c => /\/receipts\?.*month=\d{4}-\d{2}/.test(String(c[0])))).toBe(true))
    expect(get.mock.calls.some(c => /\/receipts\/summary\?month=\d{4}-\d{2}/.test(String(c[0])))).toBe(true)
  })
  it("falls back to its own totals when no summary comes back, with no truncation note", async () => {
    mount()
    expect(await screen.findByText("Total litres")).toBeTruthy()
    expect(screen.queryByText(/Showing the latest/)).toBeNull()
  })
})
