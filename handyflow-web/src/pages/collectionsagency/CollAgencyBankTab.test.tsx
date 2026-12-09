// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import CollAgencyBankTab from "./CollAgencyBankTab"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const perms = vi.hoisted(() => ({ ok: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perms.ok, usePermissions: () => perms.ok }))

const receipt = { id: "t1", clientName: "Acme", accountReference: "R-1", date: "2026-12-01", amount: 100, reference: "INV-1" }
const line = (o: any = {}) => ({ id: "l1", date: "2026-12-02", description: "EFT", reference: "INV-1", amount: 100, status: "UNMATCHED", matchKind: null, ignoreReason: null, matched: null, suggestionKind: null, suggestion: null, reason: null, ...o })
function mount(lines: any[], extra: any = {}) {
  api.get.mockImplementation((url: string) => Promise.resolve({ data: url.endsWith("/lines") ? lines : url.endsWith("/unverified-receipts") ? (extra.open ?? []) : extra.summary }))
  api.post.mockResolvedValue({ data: { data: {} } })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><CollAgencyBankTab /></QueryClientProvider>)
}

describe("CollAgencyBankTab", () => {
  beforeEach(() => { perms.ok = true; api.get.mockReset(); api.post.mockReset() })
  afterEach(() => cleanup())

  it("shows no access without permission", () => {
    perms.ok = false; mount([])
    expect(screen.getByText(/do not have access/)).toBeTruthy()
    expect(api.get).not.toHaveBeenCalled()
  })

  it("confirms the suggested receipt", async () => {
    mount([line({ suggestion: receipt, suggestionKind: "SUGGESTED", reason: "Same amount." })])
    fireEvent.click(await screen.findByRole("button", { name: "Confirm this receipt" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/collections-agency/bank/lines/l1/match", { transactionId: "t1" }))
  })

  it("ignores a line only with a reason", async () => {
    mount([line()])
    fireEvent.click(await screen.findByRole("button", { name: "Not a debtor payment" }))
    const save = screen.getByRole("button", { name: "Save" }) as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Bank fee" } })
    fireEvent.click(save)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/collections-agency/bank/lines/l1/ignore", { reason: "Bank fee" }))
  })

  it("offers only receipts with the same amount when choosing by hand", async () => {
    mount([line()], { open: [receipt, { ...receipt, id: "t2", amount: 50 }] })
    fireEvent.click(await screen.findByRole("button", { name: "Choose a receipt" }))
    expect(await screen.findByRole("button", { name: /Acme \(R-1\) · .*100/ })).toBeTruthy()
    expect(screen.queryByRole("button", { name: /50/ })).toBeNull()
  })

  it("does not offer matching for money out and offers undo for matched lines", async () => {
    mount([line({ id: "l2", amount: -45 }), line({ id: "l3", status: "MATCHED", matchKind: "AUTO", matched: receipt })])
    expect(await screen.findByText(/Money out \(not checked\)/)).toBeTruthy()
    expect(screen.queryAllByRole("button", { name: "Choose a receipt" })).toHaveLength(0)
    fireEvent.click(screen.getByRole("button", { name: "Undo" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/collections-agency/bank/lines/l3/unmatch"))
  })

  it("shows the difference once a bank balance is typed", async () => {
    mount([], { summary: { balances: { ledgerHeld: 1000, bankBalance: 1200, difference: 200, matches: false }, unmatchedCredits: 200, receiptsWithoutBankLine: 0, unmatchedCreditCount: 1, receiptsWithoutBankLineCount: 0 } })
    fireEvent.change(await screen.findByLabelText("Bank balance today"), { target: { value: "1200" } })
    expect(await screen.findByText(/bank holds .* more than the ledger/i)).toBeTruthy()
  })
})
