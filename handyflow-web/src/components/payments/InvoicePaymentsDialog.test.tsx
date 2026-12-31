// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { InvoicePaymentsDialog } from "./InvoicePaymentsDialog"
import { bankWarning, formProblem, reasonProblem, type InvoicePayment, type PaymentsOverview } from "./payments.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))

const paid = (o: Partial<InvoicePayment> = {}): InvoicePayment => ({ id: "p1", amount: 400, paidOn: "2026-12-01", bankAccountId: "b1", reference: "EFT 1", recordedByName: "Ann", ledger: "POSTED", ...o })
let overview: PaymentsOverview
const onClose = vi.fn(), onChanged = vi.fn()
beforeEach(() => {
  overview = { posts: true, secondPersonAbove: 1000, bankAccounts: [{ id: "b1", label: "FNB, Main", linked: true }, { id: "b2", label: "FNB, New", linked: false }], payments: [] }
  api.get.mockReset().mockImplementation(async () => ({ data: overview }))
  api.post.mockReset().mockResolvedValue({ data: {} })
  onClose.mockReset(); onChanged.mockReset()
})
afterEach(cleanup)
const show = (balance = 1000, canReverse = true) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
  <InvoicePaymentsDialog url="/x/i1" invoiceNumber="INV-1" balance={balance} canReverse={canReverse} onClose={onClose} onChanged={onChanged} /></QueryClientProvider>)
const button = (name: string) => screen.findByRole("button", { name })

describe("a new payment", () => {
  it("warns when no bank account is chosen, and still saves", async () => {
    show()
    expect(await screen.findByText(/No bank account chosen/)).toBeTruthy()
    fireEvent.click(await button("Save payment"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/x/i1/payments", expect.objectContaining({ amount: 1000, bankAccountId: null })))
    await waitFor(() => expect(onClose).toHaveBeenCalled())
  })
  it("sends the bank account, the day and the same key when pressed again", async () => {
    show()
    fireEvent.change(await screen.findByLabelText(/Into which bank account/), { target: { value: "b1" } })
    expect(screen.queryByText(/No bank account chosen/)).toBeNull()
    fireEvent.change(screen.getByLabelText(/Received on/), { target: { value: "2026-12-02" } })
    api.post.mockRejectedValueOnce(new Error("Network Error"))
    fireEvent.click(await button("Save payment"))
    await screen.findByRole("alert")
    fireEvent.click(await button("Save payment"))
    await waitFor(() => expect(api.post).toHaveBeenCalledTimes(2))
    const [first, second] = api.post.mock.calls.map(c => c[1])
    expect(first).toMatchObject({ bankAccountId: "b1", paidDate: "2026-12-02" })
    expect(first.idempotencyKey).toBeTruthy()
    expect(second).toEqual(first)
  })
  it("is not offered when nothing is outstanding", async () => {
    overview.payments = [paid()]
    show(0); await screen.findByText("In the ledger")
    expect(screen.queryByRole("button", { name: "Save payment" })).toBeNull()
  })
})

describe("the payments", () => {
  it("reverses one, with a reason, and says when a second person is needed", async () => {
    overview.payments = [paid({ amount: 5000 })]
    show(0)
    fireEvent.click(await button("Reverse"))
    expect(screen.getByText("A second person must approve this.")).toBeTruthy()
    expect((await button("Reverse the payment") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText(/Why is this payment reversed/), { target: { value: "Bounced at the bank" } })
    fireEvent.click(await button("Reverse the payment"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/x/i1/payments/p1/reverse", { reason: "Bounced at the bank" }))
    await waitFor(() => expect(onChanged).toHaveBeenCalled())
  })
  it("lets a second person approve or keep it, and shows the server's refusal", async () => {
    overview.payments = [paid({ reversalRequestedBy: "u1", reversalRequestedByName: "Ann", reversalReason: "Bounced at the bank" })]
    api.post.mockRejectedValueOnce({ response: { data: { message: "You asked for this reversal" } } })
    show(0)
    fireEvent.click(await button("Approve the reversal"))
    expect(await screen.findByText("You asked for this reversal")).toBeTruthy()
    fireEvent.click(await button("Keep the payment"))
    await waitFor(() => expect(api.post).toHaveBeenLastCalledWith("/x/i1/payments/p1/reversal/decline", {}))
  })
  it("posts one again after the bank account is chosen", async () => {
    overview.payments = [paid({ ledger: "PROBLEM", bankAccountId: null })]
    show(0)
    expect((await button("Post again") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText(/Bank account that received it/), { target: { value: "b1" } })
    fireEvent.click(await button("Post again"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/x/i1/payments/p1/post", { bankAccountId: "b1" }))
  })
  it("cannot be reversed without the right", async () => {
    overview.payments = [paid()]
    show(0, false); await screen.findByText("In the ledger")
    expect(screen.queryByRole("button", { name: "Reverse" })).toBeNull()
  })
})

describe("the rules", () => {
  it("checks the form, the warning and the reason", () => {
    const f = { amount: "100", paidDate: "2026-12-30", bankAccountId: "", method: "EFT", reference: "" }
    expect(formProblem(f, 100, "2026-12-31")).toBeNull()
    expect(formProblem({ ...f, amount: "0" }, 100, "2026-12-31")).toMatch(/above 0/)
    expect(formProblem({ ...f, amount: "100.01" }, 100, "2026-12-31")).toMatch(/more than/)
    expect(formProblem({ ...f, paidDate: "2027-01-01" }, 100, "2026-12-31")).toMatch(/future/)
    expect(bankWarning(overview, "b2")).toMatch(/not linked/)
    expect(bankWarning({ ...overview, posts: false }, "")).toBeNull()
    expect(reasonProblem("too short")).toMatch(/10/)
  })
})
