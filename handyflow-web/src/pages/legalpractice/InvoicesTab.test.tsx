// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import InvoicesTab from "./InvoicesTab"
import type { Posting } from "./legal.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }))
const who = vi.hoisted(() => ({ admin: true }))
vi.mock("../../api/client", () => ({ apiClient: api }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => who.admin, usePermissions: () => true }))
vi.mock("./lookups", () => ({ BASE: "/api/v1/legal-practice", useLookups: () => ({ clients: [], clientName: () => "Dlamini" }) }))

const invoice = { id: "i1", clientId: "c", matterId: null, invoiceNumber: "LP-1", description: null, issueDate: "2026-12-01", dueDate: null, subtotal: 1000, vatAmount: 150, totalAmount: 1150, amountPaid: 0, outstandingBalance: 1150, status: "SENT", notes: null }
let posting: Posting
const two = [{ id: "b1", label: "FNB, Business (…0001)", linked: true }, { id: "b2", label: "FNB, Savings (…0002)", linked: true }]

beforeEach(() => {
  who.admin = true
  posting = { rule: "ISSUE", accounting: true, businessBankAccountId: "b1", bankAccounts: two, waiting: 0, toCorrect: 0 }
  api.get.mockImplementation(async (url: string) => ({ data: url.endsWith("/posting") ? posting : { content: [invoice], totalPages: 1 } }))
  api.post.mockReset().mockResolvedValue({ data: {} })
  api.put.mockReset().mockResolvedValue({ data: {} })
})
afterEach(cleanup)

const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><InvoicesTab /></QueryClientProvider>)
const save = () => screen.getAllByRole("button", { name: "Record payment" }).at(-1) as HTMLButtonElement
const openPayment = async () => { fireEvent.click(await screen.findByRole("button", { name: "Record payment" })); await screen.findByText(/Payment on LP-1/) }

describe("recording a payment", () => {
  it("asks for the bank account and the day, and sends the same key when it is pressed again", async () => {
    show(); await openPayment()
    await screen.findByText("Choose the bank account that received the money")
    expect(save().disabled).toBe(true)
    fireEvent.change(await screen.findByLabelText("Into which bank account"), { target: { value: "b2" } })
    fireEvent.change(screen.getByLabelText("Received on"), { target: { value: "2026-12-02" } })
    api.post.mockRejectedValueOnce(new Error("Network Error"))
    fireEvent.click(save())
    await waitFor(() => expect(save().disabled).toBe(false))
    fireEvent.click(save())
    await waitFor(() => expect(api.post).toHaveBeenCalledTimes(2))
    const [first, second] = api.post.mock.calls.map(c => c[1])
    expect(first).toMatchObject({ amount: 1150, bankAccountId: "b2", paymentDate: "2026-12-02", method: "EFT" })
    expect(first.idempotencyKey).toBeTruthy()
    expect(second).toEqual(first)
  })
  it("fills in the only bank account, and asks for none without Accounting", async () => {
    posting = { ...posting, bankAccounts: [two[0]] }
    show(); await openPayment()
    await waitFor(() => expect(save().disabled).toBe(false))
    fireEvent.click(save())
    await waitFor(() => expect(api.post.mock.calls[0][1].bankAccountId).toBe("b1"))
    cleanup(); api.post.mockClear()
    posting = { ...posting, accounting: false, bankAccounts: [] }
    show(); await openPayment()
    await waitFor(() => expect(save().disabled).toBe(false))
    expect(screen.queryByLabelText("Into which bank account")).toBeNull()
  })
})

describe("the ledger panel", () => {
  it("switches on only with a business bank account, and says there is no way back", async () => {
    posting = { rule: "OLD", accounting: true, businessBankAccountId: null, bankAccounts: two, waiting: 0, toCorrect: 3 }
    show()
    expect(await screen.findByText(/3 invoices were paid before the switch/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Switch on" }))
    expect(screen.getByText(/You cannot go back to the old entries/)).toBeTruthy()
    const confirm = () => screen.getAllByRole("button", { name: "Switch on" }).at(-1) as HTMLButtonElement
    expect(confirm().disabled).toBe(true)
    fireEvent.change(screen.getByLabelText(/Business bank account/), { target: { value: "b1" } })
    fireEvent.click(confirm())
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/legal-practice/posting", { rule: "ISSUE", businessBankAccountId: "b1" }))
  })
  it("offers to post what is missing", async () => {
    posting = { ...posting, waiting: 2 }
    api.post.mockResolvedValue({ data: { ...posting, waiting: 0 } })
    show()
    fireEvent.click(await screen.findByRole("button", { name: "Post what is missing" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/legal-practice/posting/catch-up"))
  })
  it("is for administrators only", async () => {
    who.admin = false
    show(); await screen.findByText("LP-1")
    expect(screen.queryByText("Ledger")).toBeNull()
  })
})
