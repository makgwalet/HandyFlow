// @vitest-environment jsdom
import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

let perms = new Set<string>()
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
const get = vi.fn(), post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a) } }))
import InvoiceRepairTab from "./InvoiceRepairTab"

const item = (o = {}) => ({ invoiceId: "i1", invoiceNumber: "INV-0001", status: "ISSUED", issuedOn: "2026-11-02", subtotal: 100, vatTotal: 15, total: 115,
  category: "ORIGINAL_DATE", willBePostedOn: "2026-11-02", queuedAsProblem: false, ...o })
const preview = (o = {}) => ({ booksLockedThrough: "2026-09-30", count: 2, total: 345,
  counts: { originalDate: 1, priorPeriodCorrection: 1, unpostable: 0 },
  items: [item(), item({ invoiceId: "i2", invoiceNumber: "INV-0002", total: 230, category: "PRIOR_PERIOD_CORRECTION", willBePostedOn: "2026-11-29", queuedAsProblem: true })], ...o })

const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><InvoiceRepairTab /></QueryClientProvider>)

beforeEach(() => {
  perms = new Set(["ACCOUNTING_READ", "ACCOUNTING_ADMIN"])
  get.mockReset(); post.mockReset()
  get.mockResolvedValue({ data: { data: preview() } })
})
afterEach(cleanup)

describe("InvoiceRepairTab", () => {
  it("lists the invoices and what would happen to each", async () => {
    show()
    const table = await screen.findByRole("table", { name: "Invoices without a journal" })
    expect(table.textContent).toContain("INV-0001")
    expect(table.textContent).toContain("Posted on the invoice date (2026-11-02)")
    expect(table.textContent).toContain("INV-0002 (in Posting problems)")
    expect(table.textContent).toContain("prior-period correction")
    expect(screen.getByText(/Books are locked through 2026-09-30/)).toBeTruthy()
  })

  it("will not approve without a reason, then approves and runs it", async () => {
    post.mockImplementation((url: string) => Promise.resolve(url.endsWith("/approve")
      ? { data: { data: { id: "ap1", previewHash: "h", count: 2, expiresAt: "2999-01-01T00:00:00Z" } } }
      : { data: { data: { posted: 2, skipped: 0, notes: [] } } }))
    show()
    const approve = (await screen.findByRole("button", { name: "Approve this list" })) as HTMLButtonElement
    expect(approve.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason for the repair"), { target: { value: "Posting failed during the October outage" } })
    expect(approve.disabled).toBe(false)
    fireEvent.click(approve)
    expect(await screen.findByRole("button", { name: "Run the repair" })).toBeTruthy()
    expect(post).toHaveBeenCalledWith("/api/v1/accounting/invoice-ledger-repair/approve", { reason: "Posting failed during the October outage" })
    fireEvent.click(screen.getByRole("button", { name: "Run the repair" }))
    expect((await screen.findByText("2 posted.")).textContent).toBe("2 posted.")
    expect(post).toHaveBeenCalledWith("/api/v1/accounting/invoice-ledger-repair/ap1/run")
  })

  it("shows the server's reason when the same person tries to run it", async () => {
    post.mockImplementation((url: string) => url.endsWith("/approve")
      ? Promise.resolve({ data: { data: { id: "ap1", previewHash: "h", count: 2, expiresAt: "2999-01-01T00:00:00Z" } } })
      : Promise.reject({ response: { data: { message: "The person who approved the repair cannot also run it. Ask another accounting administrator." } } }))
    show()
    fireEvent.change(await screen.findByLabelText("Reason for the repair"), { target: { value: "Posting failed during the October outage" } })
    fireEvent.click(screen.getByRole("button", { name: "Approve this list" }))
    fireEvent.click(await screen.findByRole("button", { name: "Run the repair" }))
    expect((await screen.findByRole("alert")).textContent).toContain("cannot also run it")
  })

  it("offers nothing to someone without the administrator permission", async () => {
    perms = new Set(["ACCOUNTING_READ"])
    show()
    await screen.findByRole("table", { name: "Invoices without a journal" })
    expect(screen.queryByRole("button", { name: "Approve this list" })).toBeNull()
    expect(screen.getByText(/Only an accounting administrator/)).toBeTruthy()
  })

  it("says so when every invoice has its journal", async () => {
    get.mockResolvedValue({ data: { data: preview({ count: 0, total: 0, counts: { originalDate: 0, priorPeriodCorrection: 0, unpostable: 0 }, items: [] }) } })
    show()
    await waitFor(() => expect(screen.getByText(/Every issued invoice has its journal/)).toBeTruthy())
    expect(screen.queryByRole("table")).toBeNull()
  })
})
