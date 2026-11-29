import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import WriteOffPanel from "./WriteOffPanel"

const get = vi.fn(), post = vi.fn()
let perms: string[] = []
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.includes(p) }))
vi.mock("../../store/auth.store", () => ({ useAuthStore: (sel: (s: unknown) => unknown) => sel({ user: { userId: "me" } }) }))

const wrap = (status = "OVERDUE", balance = 500) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><WriteOffPanel invoiceId="i1" status={status} balance={balance} /></QueryClientProvider>)
const w = (o: Record<string, unknown> = {}) => ({ id: "w1", invoiceId: "i1", invoiceNumber: "INV-1", seq: 1, amount: 300, vatAmount: 0, reliefClaimed: false, reliefNote: null, debtSold: false,
  reason: "Customer untraceable", status: "REQUESTED", requestedBy: "other", requestedAt: "2026-11-20T10:00:00", decidedBy: null, decidedAt: null, decisionNote: null, writtenOffOn: null, recovered: 0, recoveredVat: 0, ...o })

beforeEach(() => { perms = ["CREDIT_NOTE_ISSUE", "CREDIT_NOTE_APPROVE", "INVOICE_PAYMENT"]; get.mockReset(); post.mockReset(); get.mockResolvedValue({ data: { data: [] } }) })
afterEach(cleanup)

describe("write-off panel", () => {
  it("shows nothing when there is nothing to write off and no history", async () => {
    const { container } = wrap("PAID", 0)
    await waitFor(() => expect(get).toHaveBeenCalled())
    expect(container.textContent).toBe("")
  })
  it("refuses an amount above the balance without asking the server", async () => {
    wrap()
    fireEvent.click(await screen.findByText("Write off bad debt"))
    fireEvent.change(screen.getByLabelText(/Amount to write off/), { target: { value: "600" } })
    fireEvent.change(screen.getByLabelText(/Why can this not/), { target: { value: "Gone" } })
    fireEvent.click(screen.getByText("Send for approval"))
    expect(await screen.findByText(/more than the/)).toBeTruthy()
    expect(post).not.toHaveBeenCalled()
  })
  it("sends a request with the amount, reason and whether the debt was sold", async () => {
    post.mockResolvedValue({ data: { data: {} } })
    wrap()
    fireEvent.click(await screen.findByText("Write off bad debt"))
    fireEvent.change(screen.getByLabelText(/Amount to write off/), { target: { value: "300" } })
    fireEvent.change(screen.getByLabelText(/Why can this not/), { target: { value: "Customer untraceable" } })
    fireEvent.click(screen.getByText("Send for approval"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/invoicing/write-offs/invoice/i1", { amount: 300, reason: "Customer untraceable", debtSold: false }))
  })
  it("lets someone else approve, and not the person who asked", async () => {
    get.mockResolvedValue({ data: { data: [w()] } })
    post.mockResolvedValue({ data: { data: {} } })
    wrap()
    fireEvent.click(await screen.findByLabelText(/Approve write-off of/))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/invoicing/write-offs/w1/approve", {}))
    cleanup(); get.mockResolvedValue({ data: { data: [w({ requestedBy: "me" })] } })
    wrap()
    expect(await screen.findByText(/Waiting for someone else/)).toBeTruthy()
    expect(screen.queryByLabelText(/Approve write-off of/)).toBeNull()
  })
  it("offers reversal only before anything is recovered, and recovery while something is unrecovered", async () => {
    get.mockResolvedValue({ data: { data: [w({ status: "APPROVED", recovered: 0 })] } })
    wrap("WRITTEN_OFF", 0)
    expect(await screen.findByLabelText(/Reverse write-off of/)).toBeTruthy()
    expect(screen.getByText("Record recovery")).toBeTruthy()
    cleanup(); get.mockResolvedValue({ data: { data: [w({ status: "APPROVED", recovered: 300 })] } })
    wrap("WRITTEN_OFF", 0)
    await screen.findByText(/300.* recovered\./)
    expect(screen.queryByLabelText(/Reverse write-off of/)).toBeNull()
    expect(screen.queryByText("Record recovery")).toBeNull()
  })
  it("a person without the permissions sees the history but no actions", async () => {
    perms = []
    get.mockResolvedValue({ data: { data: [w({ requestedBy: "other" })] } })
    wrap()
    await screen.findByText(/Waiting for approval/)
    expect(screen.queryByText("Write off bad debt")).toBeNull()
    expect(screen.queryByLabelText(/Approve write-off of/)).toBeNull()
  })
})
