// @vitest-environment jsdom
import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a) } }))
import AgingTab from "./AgingTab"

const base = { asAt: "2026-11-29", current: 0, days1to30: 0, days31to60: 0, days61to90: 0, over90: 0 }
const ar = { ...base, total: 100, days1to30: 100,
  lines: [{ invoiceId: "i1", invoiceNumber: "INV-1", customerName: "Acme", dueDate: "2026-11-01", daysOverdue: 28, balance: 100, bucket: "1-30" }] }
const ap = { ...base, total: 50, current: 50,
  lines: [{ billId: "b1", billNumber: "BILL-9", supplierName: "Parts Co", dueDate: "2026-12-10", daysOverdue: 0, balance: 50, bucket: "CURRENT" }] }
const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><AgingTab /></QueryClientProvider>)

beforeEach(() => {
  get.mockReset()
  get.mockImplementation((url: string) => url === "/api/v1/ap/aging" ? Promise.resolve({ data: { data: ap } }) : Promise.resolve({ data: { data: ar } }))
})
afterEach(cleanup)

describe("AgingTab", () => {
  it("starts with receivables and does not touch payables", async () => {
    show()
    await screen.findByText("INV-1")
    expect(screen.getByText("AR Aging Report")).toBeTruthy()
    expect(get.mock.calls.some(c => c[0] === "/api/v1/ap/aging")).toBe(false)
  })

  it("shows payables bills and suppliers when switched", async () => {
    show()
    await screen.findByText("INV-1")
    fireEvent.click(screen.getByRole("tab", { name: "Payables (suppliers)" }))
    await screen.findByText("BILL-9")
    expect(screen.getByText("Parts Co")).toBeTruthy()
    expect(screen.getByText("AP Aging Report")).toBeTruthy()
    expect(screen.getByText("Total Outstanding AP")).toBeTruthy()
  })

  it("explains a refusal on payables instead of a vague failure", async () => {
    get.mockImplementation((url: string) => url === "/api/v1/ap/aging"
      ? Promise.reject({ response: { status: 403 } }) : Promise.resolve({ data: { data: ar } }))
    show()
    await screen.findByText("INV-1")
    fireEvent.click(screen.getByRole("tab", { name: "Payables (suppliers)" }))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/AP read access/))
    expect(screen.getByRole("tab", { name: "Receivables (customers)" })).toBeTruthy()
  })
})
