import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup, fireEvent } from "@testing-library/react"
import PosSalesReport from "./PosSalesReport"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>

const line = (o: object) => ({ key: "k", label: "L", salesCount: 1, salesTotal: 100, refundCount: 0, refundTotal: 0, netTotal: 100, netVat: 13, ...o })

describe("PosSalesReport", () => {
  beforeEach(() => { get.mockReset(); get.mockResolvedValue({ data: { data: null } }) })
  afterEach(cleanup)

  it("asks for the chosen grouping and shows each line and the totals", async () => {
    get.mockResolvedValue({ data: { data: {
      groupBy: "CASHIER", from: "2026-12-10", to: "2026-12-16", timeZone: "Africa/Johannesburg",
      groups: [line({ key: "a", label: "Ann", salesCount: 3, netTotal: 300 }), line({ key: "b", label: "Bo" })],
      totals: line({ key: "ALL", label: "All", salesCount: 4, netTotal: 400 }) } } })
    render(<PosSalesReport />)
    fireEvent.change(screen.getByDisplayValue("Till"), { target: { value: "CASHIER" } })
    fireEvent.click(screen.getByText("Show"))
    await screen.findByText("Ann")
    expect(screen.getByText("Bo")).toBeTruthy()
    expect(screen.getByText("All")).toBeTruthy()
    expect(get.mock.calls[0][1].params.groupBy).toBe("CASHIER")
    expect(screen.getByText("Days are in Africa/Johannesburg time.")).toBeTruthy()
  })

  it("says so when there is nothing in the period", async () => {
    get.mockResolvedValue({ data: { data: { groupBy: "TILL", from: "a", to: "b", timeZone: "Africa/Johannesburg", groups: [], totals: line({}) } } })
    render(<PosSalesReport />)
    fireEvent.click(screen.getByText("Show"))
    await screen.findByText("No sales or refunds in this period.")
  })

  it("does not ask when the dates are wrong", () => {
    render(<PosSalesReport />)
    const dates = document.querySelectorAll("input[type=date]")
    fireEvent.change(dates[0], { target: { value: "2026-12-20" } })
    fireEvent.change(dates[1], { target: { value: "2026-12-01" } })
    expect(screen.getByText("The to date is before the from date.")).toBeTruthy()
    expect((screen.getByText("Show") as HTMLButtonElement).disabled).toBe(true)
    expect(get).not.toHaveBeenCalled()
  })

  it("shows the server's message when the request fails", async () => {
    get.mockImplementation(() => Promise.reject({ response: { data: { message: "Choose at most 366 days at a time" } } }))
    render(<PosSalesReport />)
    fireEvent.click(screen.getByText("Show"))
    await screen.findByText("Choose at most 366 days at a time")
  })
})
