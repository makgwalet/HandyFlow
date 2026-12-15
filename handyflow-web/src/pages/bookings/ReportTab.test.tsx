import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import ReportTab from "./ReportTab"
import { apiClient } from "../../api/client"
import type { BookingReport } from "./report.logic"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>

const report: BookingReport = {
  from: "2026-12-01", to: "2026-12-31",
  totals: { total: 5, pending: 0, confirmed: 1, inProgress: 0, completed: 2, cancelled: 1, noShow: 1, noShowPercent: 33.3, cancelledPercent: 20, revenue: 300, lostToNoShows: 900, averageSale: 150 },
  byService: [{ name: "Haircut", booked: 3, completed: 2, noShow: 0, noShowPercent: 0, revenue: 300, bookedHours: 1.5, revenuePerHour: 300 }, { name: "Colour", booked: 1, completed: 0, noShow: 1, noShowPercent: 100, revenue: 0, bookedHours: 2, revenuePerHour: null }],
  byPerson: [{ name: "Nomsa", booked: 3, completed: 2, noShow: 0, noShowPercent: 0, revenue: 300, bookedHours: 1.5, revenuePerHour: 300 }],
  bySource: [{ source: "ONLINE", total: 2, cancelled: 0 }, { source: "STAFF", total: 3, cancelled: 1 }],
  byWeekday: [1, 2, 3, 4, 5, 6, 7].map(k => ({ key: k, count: k === 1 ? 3 : 0 })), byHour: Array.from({ length: 24 }, (_, k) => ({ key: k, count: k === 9 ? 3 : 0 })),
  busiestWeekday: 1, busiestHour: 9,
}

function show() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><ReportTab /></QueryClientProvider>)
}

describe("bookings report", () => {
  beforeEach(() => { vi.clearAllMocks(); get.mockResolvedValue({ data: { data: report } }) })
  afterEach(() => cleanup())

  it("shows the totals, the tables and the busiest times", async () => {
    show()
    expect(await screen.findByText("No-show rate")).toBeTruthy()
    expect(screen.getByText("33,3%")).toBeTruthy()
    expect(screen.getByRole("table", { name: "By service" }).textContent).toContain("Haircut")
    expect(screen.getByRole("table", { name: "By person" }).textContent).toContain("Nomsa")
    expect(screen.getByText("Monday")).toBeTruthy()
    expect(screen.getByText("Online booking page")).toBeTruthy()
    expect(get).toHaveBeenCalledWith("/api/v1/bookings/report", { params: expect.objectContaining({ from: expect.any(String), to: expect.any(String) }) })
  })

  it("does not ask the server for a range that makes no sense", async () => {
    show()
    await screen.findByText("No-show rate")
    fireEvent.change(screen.getByLabelText("To"), { target: { value: "2026-12-31" } })
    fireEvent.change(screen.getByLabelText("From"), { target: { value: "2026-12-31" } })
    await waitFor(() => expect(get).toHaveBeenCalled())
    get.mockClear()
    fireEvent.change(screen.getByLabelText("To"), { target: { value: "2026-12-01" } })
    expect((await screen.findByRole("alert")).textContent).toContain("cannot be before")
    expect(get).not.toHaveBeenCalled()
  })

  it("says so when there are no appointments", async () => {
    get.mockResolvedValue({ data: { data: { ...report, totals: { ...report.totals, total: 0 } } } })
    show()
    await waitFor(() => expect(screen.getByText("No appointments in these days.")).toBeTruthy())
  })

  it("asks again for another quick range", async () => {
    show()
    await screen.findByText("No-show rate")
    fireEvent.click(screen.getByRole("button", { name: "Last 30 days" }))
    await waitFor(() => expect(get).toHaveBeenCalledTimes(2))
  })
})
