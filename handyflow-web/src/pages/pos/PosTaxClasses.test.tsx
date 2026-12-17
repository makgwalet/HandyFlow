import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup, waitFor, fireEvent } from "@testing-library/react"
import PosTaxClasses from "./PosTaxClasses"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>

const report = (over = {}) => ({
  from: "2026-12-01", to: "2026-12-01", timeZone: "Africa/Johannesburg",
  lines: [
    { taxClass: "STANDARD", label: "Standard-rated", net: 100, vat: 15, gross: 115 },
    { taxClass: "EXEMPT", label: "Exempt", net: 50, vat: 0, gross: 50 },
    { taxClass: "NOT_RECORDED", label: "Not recorded", net: 10, vat: 0, gross: 10 },
  ],
  total: { taxClass: "TOTAL", label: "Total", net: 160, vat: 15, gross: 175 },
  transactionVat: 15, transactionTotal: 175, vatDifference: 0, totalDifference: 0,
  notes: ["Not a VAT return."], ...over,
})

describe("PosTaxClasses", () => {
  beforeEach(() => { get.mockReset(); get.mockResolvedValue({ data: { data: report() } }) })
  afterEach(cleanup)

  it("lists each class with a total and says some takings have no recorded class", async () => {
    render(<PosTaxClasses />)
    fireEvent.click(screen.getByText("Show"))
    await waitFor(() => expect(screen.getByText("Standard-rated")).toBeTruthy())
    expect(get.mock.calls[0][0]).toBe("/api/v1/pos/reports/tax-classes")
    expect(screen.getByText("Exempt")).toBeTruthy()
    expect(screen.getAllByText("Total").length).toBe(2)
    expect(screen.getByText(/no recorded class/)).toBeTruthy()
    expect(screen.queryByRole("alert")).toBeNull()
  })

  it("warns when the sales and the lines do not agree", async () => {
    get.mockResolvedValue({ data: { data: report({ vatDifference: -1.5, totalDifference: -11.5 }) } })
    render(<PosTaxClasses />)
    fireEvent.click(screen.getByText("Show"))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/accountant/))
  })

  it("shows the server's message when it refuses", async () => {
    get.mockRejectedValue({ response: { data: { message: "Choose at most 366 days at a time" } } })
    render(<PosTaxClasses />)
    fireEvent.click(screen.getByText("Show"))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toContain("366"))
  })
})
