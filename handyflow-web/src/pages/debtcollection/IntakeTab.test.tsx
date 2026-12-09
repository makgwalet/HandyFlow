// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import IntakeTab from "./IntakeTab"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const row = (o: any = {}) => ({ customerId: "c1", customerName: "Acme", overdueCount: 2, overdueOwed: 300, oldestDaysOverdue: 70, allOutstanding: 450, ...o })
function mount(o: any) {
  api.get.mockResolvedValue({ data: { data: { rows: [], totalCustomers: 0, truncated: false, walkInInvoices: 0, noDueDate: 0, ...o } } }); api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><IntakeTab /></QueryClientProvider>)
}
describe("IntakeTab", () => {
  beforeEach(() => { api.get.mockReset(); api.post.mockReset() })
  afterEach(() => cleanup())
  it("lists customers and asks for confirmation before opening, saying what the case will cover", async () => {
    mount({ rows: [row()], totalCustomers: 1 })
    expect(await screen.findByText("Acme")).toBeTruthy()
    expect(api.get).toHaveBeenCalledWith("/api/v1/debtcollection/intake/overdue", { params: { minDaysOverdue: 30 } })
    fireEvent.click(screen.getByRole("button", { name: "Open case" }))
    expect(screen.getByText(/including invoices not yet overdue/)).toBeTruthy()
    expect(api.post).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole("button", { name: "Confirm: open case" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/cases/open-for-customer", { customerId: "c1" }))
  })
  it("sends the filters and does not query on a bad one", async () => {
    mount({})
    fireEvent.change(await screen.findByLabelText(/Owing at least/), { target: { value: "500" } })
    await waitFor(() => expect(api.get).toHaveBeenLastCalledWith("/api/v1/debtcollection/intake/overdue", { params: { minDaysOverdue: 30, minBalance: 500 } }))
    const calls = api.get.mock.calls.length
    fireEvent.change(screen.getByLabelText(/Overdue by at least/), { target: { value: "0" } })
    expect(screen.getByText(/1 or more/)).toBeTruthy()
    expect(api.get.mock.calls.length).toBe(calls)
  })
  it("shows what is left out and the empty state", async () => {
    mount({ walkInInvoices: 3, noDueDate: 1 })
    expect(await screen.findByText(/No customer matches/)).toBeTruthy()
    expect(screen.getByText(/3 outstanding invoices have no customer/)).toBeTruthy()
    expect(screen.getByText(/1 outstanding invoice has no due date/)).toBeTruthy()
  })
  it("shows the server's refusal when opening fails", async () => {
    mount({ rows: [row()], totalCustomers: 1 })
    api.post.mockRejectedValueOnce({ response: { data: { message: "This customer already has an open case." } } })
    fireEvent.click(await screen.findByRole("button", { name: "Open case" }))
    fireEvent.click(screen.getByRole("button", { name: "Confirm: open case" }))
    expect(await screen.findByText(/already has an open case/)).toBeTruthy()
  })
})
