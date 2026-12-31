import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

// Cancelling an approved bill takes two people and a reason; the old cancellations that still count are shown and not touched.
let perms = new Set<string>()
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
const get = vi.fn(), post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: vi.fn() } }))
import { BillsTab } from "./BillsTab"

const base = { id: "b1", supplierId: null, supplierName: "Acme", billNumber: "INV-1", billDate: "2026-12-01", dueDate: "2027-01-01", category: "OTHER", description: "Stock", amount: 100, vatAmount: 15, totalAmount: 115,
  currency: "ZAR", status: "APPROVED", overdue: false, daysUntilDue: 5, hasAttachment: false, hasPop: false, paymentRef: null, batchId: null, notes: null, paidAt: null, createdAt: "2026-12-01T00:00:00Z",
  firstApprovedBy: null, firstApprovedAt: null, rejectionReason: null, paidAmount: 0, creditedAmount: 0, balance: 115 }
const waiting = { ...base, cancelWaiting: true, cancelReason: "Captured twice" }
let bill: object, counted: object[]

beforeEach(() => {
  perms = new Set(["AP_READ", "AP_MANAGE", "AP_APPROVE", "AP_PAY"]); bill = base; counted = []
  get.mockReset().mockImplementation((url: string) => Promise.resolve({ data: { data: url.includes("cancelled-with-journal") ? counted : url.includes("/payments") ? [] : url.includes("bank-accounts") ? { content: [] } : { content: [bill] } } }))
  post.mockReset().mockResolvedValue({ data: { data: waiting } })
})
afterEach(cleanup)

async function open() {
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><BillsTab onRefreshSummary={() => {}} /></QueryClientProvider>)
  fireEvent.click(await screen.findByText(/#INV-1/))
}

describe("Cancelling a bill", () => {
  it("asks for a reason, and then waits for a second person", async () => {
    await open()
    fireEvent.click(await screen.findByRole("button", { name: "Cancel bill" }))
    const ask = screen.getByRole("button", { name: "Ask to cancel" }) as HTMLButtonElement
    expect(ask.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "  Captured twice " } })
    fireEvent.click(ask)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/ap/bills/b1/cancel", { reason: "Captured twice" }))
    await screen.findByText("Somebody asked to cancel this bill")
    expect(screen.queryByRole("button", { name: /Pay bill/ })).toBeNull()
    fireEvent.click(screen.getByRole("button", { name: "Agree and cancel the bill" }))
    await waitFor(() => expect(post).toHaveBeenLastCalledWith("/api/v1/ap/bills/b1/cancel/confirm", undefined))
  })

  it("says why the server refused, and keeps what was typed", async () => {
    post.mockRejectedValue({ response: { data: { message: "Bill INV-1 is in payment batch EFT-0001. Cancel that batch first" } } })
    await open()
    fireEvent.click(await screen.findByRole("button", { name: "Cancel bill" }))
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Captured twice" } })
    fireEvent.click(screen.getByRole("button", { name: "Ask to cancel" }))
    expect((await screen.findByRole("alert")).textContent).toContain("EFT-0001")
    expect((screen.getByLabelText("Reason") as HTMLTextAreaElement).value).toBe("Captured twice")
  })

  it("somebody who may not approve can keep the bill but not agree", async () => {
    perms = new Set(["AP_READ", "AP_MANAGE"]); bill = waiting
    await open()
    await screen.findByRole("button", { name: "Keep the bill" })
    expect(screen.queryByRole("button", { name: "Agree and cancel the bill" })).toBeNull()
    fireEvent.click(screen.getByRole("button", { name: "Keep the bill" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/ap/bills/b1/cancel/keep", undefined))
  })

  it("only looks: no cancel button", async () => {
    perms = new Set(["AP_READ"])
    await open()
    await screen.findAllByText(/Acme/)
    expect(screen.queryByRole("button", { name: "Cancel bill" })).toBeNull()
  })

  it("lists old cancellations that still count, with the correction", async () => {
    counted = [{ billId: "x", billNumber: "77", supplierName: "Beta", totalAmount: 115, vatAmount: 15, journalNumber: "JE-2026-00004", journalDate: "2026-09-03", waitingReversal: null, vatDeclared: true, correctionDate: "2026-12-31",
      correction: [{ accountCode: "2010", accountName: "Accounts Payable", debit: 115, credit: 0 }, { accountCode: "1300", accountName: "VAT Input", debit: 0, credit: 15 }] }]
    await open()
    await screen.findByText("1 cancelled bill still counts in the ledger")
    expect(screen.getByText(/VAT period that is closed/)).toBeTruthy()
    expect(screen.getByText("2010 Accounts Payable")).toBeTruthy()
    expect(post).not.toHaveBeenCalled()
  })
})
