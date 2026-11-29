// @vitest-environment jsdom
import { afterEach, describe, it, expect, vi } from "vitest"
import { cleanup, render, screen } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a) } }))
import ArReconciliationPanel from "./ArReconciliationPanel"

const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ArReconciliationPanel /></QueryClientProvider>)
afterEach(() => { cleanup(); get.mockReset() })

describe("ArReconciliationPanel", () => {
  it("says so when the ledger and the invoices agree", async () => {
    get.mockResolvedValue({ data: { data: { asAt: "2026-11-29", ledgerBalance: 100, invoiceBalance: 100, difference: 0, matches: true, hints: [], openPostingProblems: 0, draftJournals: 0 } } })
    show()
    expect((await screen.findByRole("status")).textContent).toContain("agree")
    expect(get).toHaveBeenCalledWith("/api/v1/accounting/reports/ar-reconciliation")
  })

  it("shows the difference and the likely causes when they do not", async () => {
    get.mockResolvedValue({ data: { data: { asAt: "2026-11-29", ledgerBalance: 150, invoiceBalance: 100, difference: 50, matches: false,
      hints: ["2 postings have failed and are not in the ledger. Fix them under Posting problems"], openPostingProblems: 2, draftJournals: 0 } } })
    show()
    const box = await screen.findByRole("status")
    expect(box.textContent).toMatch(/differ by R 50,00/)
    expect(box.textContent).toContain("2 postings have failed")
  })

  it("lists the issued invoices that are not in the ledger when the two differ", async () => {
    get.mockImplementation((url: string) => Promise.resolve(url.endsWith("/unposted")
      ? { data: { data: { invoices: [
            { invoiceId: "a", invoiceNumber: "INV-0001", customer: "Acme", issuedOn: "2026-11-01", total: 115, queued: true },
            { invoiceId: "b", invoiceNumber: "INV-0002", customer: "", issuedOn: null, total: 230, queued: false }],
          totalCount: 60, totalAmount: 345, cut: true, note: "60 issued invoices have no journal in the ledger (R 345)" } } }
      : { data: { data: { asAt: "2026-11-29", ledgerBalance: 50, invoiceBalance: 400, difference: -350, matches: false, hints: [], openPostingProblems: 0, draftJournals: 0 } } }))
    show()
    const table = await screen.findByRole("table", { name: "Invoices not in the ledger" })
    expect(table.textContent).toContain("INV-0001")
    expect(table.textContent).toContain("In Posting problems")
    expect(table.textContent).toContain("Never posted")
    expect(screen.getByRole("status").textContent).toContain("60 issued invoices have no journal")
    expect(screen.getByRole("status").textContent).toContain("Showing the first 2 of 60")
    expect(get).toHaveBeenCalledWith("/api/v1/accounting/reports/ar-reconciliation/unposted")
  })

  it("does not ask for the unposted list when the ledger and the invoices agree", async () => {
    get.mockResolvedValue({ data: { data: { asAt: "2026-11-29", ledgerBalance: 100, invoiceBalance: 100, difference: 0, matches: true, hints: [], openPostingProblems: 0, draftJournals: 0 } } })
    show()
    await screen.findByRole("status")
    expect(get).toHaveBeenCalledTimes(1)
  })

  it("shows nothing when it cannot be read", async () => {
    get.mockRejectedValue(new Error("no"))
    show()
    await new Promise(r => setTimeout(r, 30))
    expect(screen.queryByRole("status")).toBeNull()
  })
})
