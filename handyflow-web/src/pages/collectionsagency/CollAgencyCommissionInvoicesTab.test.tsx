// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import CollAgencyCommissionInvoicesTab from "./CollAgencyCommissionInvoicesTab"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))

const inv = (o: any = {}) => ({ id: "i1", clientId: "c1", invoiceNumber: "CI-001", description: "Commission for November", invoiceDate: "2026-12-01", dueDate: "2026-12-31", subtotal: 100, vatAmount: 15, total: 115, amountPaid: 0, balance: 115, status: "SENT", sentAt: null, paidAt: null, ...o })
const mount = (rows: any[]) => { api.get.mockResolvedValue({ data: { content: rows } }); api.post.mockResolvedValue({ data: {} }); render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><CollAgencyCommissionInvoicesTab clientId="c1" /></QueryClientProvider>) }

describe("CollAgencyCommissionInvoicesTab", () => {
  beforeEach(() => { api.get.mockReset(); api.post.mockReset() })
  afterEach(() => cleanup())

  it("says when there are no invoices", async () => { mount([]); expect(await screen.findByText("No commission invoices yet.")).toBeTruthy() })
  it("asks for the client's invoices", async () => { mount([inv()]); await screen.findByText("CI-001"); expect(api.get).toHaveBeenCalledWith("/api/v1/collections-agency/clients/c1/commission-invoices?size=50") })
  it("offers a payment only while something is owing", async () => {
    mount([inv(), inv({ id: "i2", invoiceNumber: "CI-002", balance: 0, amountPaid: 115, status: "PAID" })])
    await screen.findByText("CI-002")
    expect(screen.getAllByRole("button", { name: "Record payment" })).toHaveLength(1)
  })
  it("records a payment for the balance by default", async () => {
    mount([inv()])
    fireEvent.click(await screen.findByRole("button", { name: "Record payment" }))
    expect((screen.getByRole("spinbutton") as HTMLInputElement).value).toBe("115")
    fireEvent.click(screen.getAllByRole("button", { name: "Record payment" }).pop()!)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/collections-agency/commission-invoices/i1/payments", { amount: 115 }))
  })
  it("shows the server's message when the payment is refused", async () => {
    mount([inv()]); api.post.mockRejectedValueOnce({ response: { data: { message: "Payment exceeds balance" } } })
    fireEvent.click(await screen.findByRole("button", { name: "Record payment" }))
    fireEvent.click(screen.getAllByRole("button", { name: "Record payment" }).pop()!)
    expect(await screen.findByText("Payment exceeds balance")).toBeTruthy()
  })
})
