// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import LedgerPanel from "./LedgerPanel"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))

const payment = (over: any = {}) => ({ id: "e1", entryType: "PAYMENT", amount: 500, allocatedPrincipal: 450, allocatedFees: 50, effectiveDate: "2026-12-01", source: "EFT", externalReference: "REF1", ...over })
const summary = (over: any = {}) => ({ netRecovered: 500, principalRecoveredNet: 450, feesOutstanding: 120, liveInvoicingOutstanding: 1000, caseSnapshotOutstanding: 1000, ...over })

function mount(entries: any[], sum: any = summary(), canManage = true, canAdmin = false) {
  api.get.mockImplementation(async (url: string) =>
    url.endsWith("/ledger/summary") ? { data: { data: sum } }
    : url.endsWith("/fee-rules/approved") ? { data: { data: [{ id: "r1", code: "LETTER_FEE", description: "Letter of demand fee" }] } }
    : { data: { data: entries } })
  api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <LedgerPanel caseId="c1" canManage={canManage} canAdmin={canAdmin} />
  </QueryClientProvider>)
}

describe("LedgerPanel", () => {
  beforeEach(() => vi.clearAllMocks())
  afterEach(() => cleanup())

  it("shows totals and entries", async () => {
    mount([payment()])
    expect(await screen.findByText("Recovered (net)")).toBeTruthy()
    expect(await screen.findByText(/REF1/)).toBeTruthy()
    expect(screen.getByText(/principal R/)).toBeTruthy()
  })

  it("warns when the case and Invoicing disagree about what is owed", async () => {
    mount([], summary({ caseSnapshotOutstanding: 900 }))
    expect(await screen.findByText(/Invoicing shows/)).toBeTruthy()
  })

  it("hides actions without permission", async () => {
    mount([payment()], summary(), false, false)
    await screen.findByText(/REF1/)
    expect(screen.queryByText("+ Record payment")).toBeNull()
    expect(screen.queryByText("Reverse")).toBeNull()
  })

  it("records a payment", async () => {
    mount([])
    fireEvent.click(await screen.findByText("+ Record payment"))
    expect((screen.getByText("Save payment") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Amount received"), { target: { value: "300" } })
    fireEvent.change(screen.getByLabelText("Paid by"), { target: { value: "EFT" } })
    fireEvent.change(screen.getByLabelText("Bank reference"), { target: { value: "BK77" } })
    fireEvent.click(screen.getByText("Save payment"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/cases/c1/ledger/payments",
      { amount: 300, source: "EFT", externalReference: "BK77", allocateToFees: null }))
  })

  it("charges an approved fee by code, without typing an amount", async () => {
    mount([])
    fireEvent.click(await screen.findByText("+ Charge fee"))
    await screen.findByText(/LETTER_FEE/)
    fireEvent.change(screen.getByLabelText("Fee"), { target: { value: "LETTER_FEE" } })
    fireEvent.click(screen.getByText("Charge fee", { selector: "button:not([style*='background: none'])" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/cases/c1/ledger/fees", { ruleCode: "LETTER_FEE" }))
  })

  it("lets admins reverse a payment once, with a reason", async () => {
    mount([payment(), payment({ id: "e2", entryType: "REVERSAL", reversalOfId: "e1", amount: 500 }), payment({ id: "e3", externalReference: "REF3" })], summary(), true, true)
    const buttons = await screen.findAllByText("Reverse")
    expect(buttons.length).toBe(1)
    fireEvent.click(buttons[0])
    expect((screen.getByText("Confirm reversal") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason for reversing"), { target: { value: "EFT bounced" } })
    fireEvent.click(screen.getByText("Confirm reversal"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/ledger/entries/e3/reverse", { reason: "EFT bounced" }))
  })

  it("limits a waiver to the fees owed and shows server errors", async () => {
    mount([], summary({ feesOutstanding: 100 }), true, true)
    api.post.mockRejectedValue({ response: { data: { message: "Waiver exceeds fees owed" } } })
    fireEvent.click(await screen.findByText("Waive fees"))
    fireEvent.change(screen.getByLabelText("Amount to waive"), { target: { value: "150" } })
    expect(screen.getByText(/Only R 100.00/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Amount to waive"), { target: { value: "50" } })
    fireEvent.change(screen.getByLabelText("Reason for waiving"), { target: { value: "Hardship" } })
    fireEvent.click(screen.getByText("Waive"))
    expect(await screen.findByText("Waiver exceeds fees owed")).toBeTruthy()
  })
})
