import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup, waitFor, fireEvent } from "@testing-library/react"
import PosAccountInvoices from "./PosAccountInvoices"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>

const row = (over = {}) => ({ saleId: "s1", transactionNumber: "TXN-0001", soldAt: "2026-12-01T08:00:00Z", customerId: "c1", customerName: "Acme",
  total: 230, state: null, invoiceNumber: null, note: null, ...over })

describe("PosAccountInvoices", () => {
  beforeEach(() => { get.mockReset(); post.mockReset(); get.mockResolvedValue({ data: { data: [row()] } }) })
  afterEach(cleanup)

  it("lists a sale and makes a draft on request, then reloads", async () => {
    post.mockResolvedValue({ data: { data: row({ state: "CREATED", invoiceNumber: "INV-7" }) } })
    render(<PosAccountInvoices />)
    await waitFor(() => expect(screen.getByText("TXN-0001")).toBeTruthy())
    get.mockResolvedValue({ data: { data: [] } })
    fireEvent.click(screen.getByText("Make draft invoice"))
    await waitFor(() => expect(screen.getByRole("status").textContent).toMatch(/INV-7/))
    expect(post.mock.calls[0][0]).toBe("/api/v1/pos/transactions/s1/invoice")
    await waitFor(() => expect(screen.getByText(/Every sale on account has an invoice/)).toBeTruthy())
  })

  it("offers no button for a sale whose invoice exists but is not linked", async () => {
    get.mockResolvedValue({ data: { data: [row({ state: "NOT_LINKED", invoiceNumber: "INV-9" })] } })
    render(<PosAccountInvoices />)
    await waitFor(() => expect(screen.getByText(/Do not make another/)).toBeTruthy())
    expect(screen.queryByRole("button")).toBeNull()
  })

  it("shows the server's reason when making the draft fails", async () => {
    post.mockRejectedValue({ response: { data: { message: "The invoice could not be created: Customer unknown." } } })
    render(<PosAccountInvoices />)
    await waitFor(() => expect(screen.getByText("Make draft invoice")).toBeTruthy())
    fireEvent.click(screen.getByText("Make draft invoice"))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/Customer unknown/))
  })
})
