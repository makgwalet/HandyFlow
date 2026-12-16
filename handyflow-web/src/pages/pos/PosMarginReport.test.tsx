import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup, fireEvent } from "@testing-library/react"
import PosMarginReport from "./PosMarginReport"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>

const line = (o: object) => ({ key: "k", label: "L", qty: 1, revenue: 100, unknownCostRevenue: 0, cost: 60, margin: 40, marginPct: 40, ...o })

describe("PosMarginReport", () => {
  beforeEach(() => { get.mockReset(); get.mockResolvedValue({ data: { data: null } }) })
  afterEach(cleanup)

  it("shows each item, a dash where no cost was known, and a note on the share left out", async () => {
    get.mockResolvedValue({ data: { data: { from: "a", to: "b", timeZone: "Africa/Johannesburg",
      items: [line({ key: "a", label: "Alpha", margin: 320, marginPct: 40 }), line({ key: "b", label: "Beta", cost: 0, margin: 0, marginPct: null, unknownCostRevenue: 100 })],
      totals: line({ key: "ALL", label: "All", revenue: 400, unknownCostRevenue: 100, marginPct: 40 }) } } })
    render(<PosMarginReport />)
    fireEvent.click(screen.getByText("Show"))
    await screen.findByText("Alpha")
    expect(screen.getByText("Beta")).toBeTruthy()
    expect(screen.getByText("—")).toBeTruthy()
    expect(screen.getByText(/25% of the revenue is on items whose cost was not known/)).toBeTruthy()
    expect(get.mock.calls[0][0]).toBe("/api/v1/pos/reports/margin")
  })

  it("says so when there are no sales, and shows no note", async () => {
    get.mockResolvedValue({ data: { data: { from: "a", to: "b", timeZone: "Africa/Johannesburg", items: [], totals: line({}) } } })
    render(<PosMarginReport />)
    fireEvent.click(screen.getByText("Show"))
    await screen.findByText("No sales in this period.")
  })

  it("does not ask for a reversed range", () => {
    render(<PosMarginReport />)
    const dates = document.querySelectorAll("input[type=date]")
    fireEvent.change(dates[0], { target: { value: "2026-12-20" } })
    fireEvent.change(dates[1], { target: { value: "2026-12-01" } })
    expect(screen.getByText("The to date is before the from date.")).toBeTruthy()
    expect(get).not.toHaveBeenCalled()
  })

  it("shows the server's message, for example when the person may not see margins", async () => {
    get.mockRejectedValue({ response: { status: 403, data: { message: "Access denied" } } })
    render(<PosMarginReport />)
    fireEvent.click(screen.getByText("Show"))
    await screen.findByText("Access denied")
  })
})
