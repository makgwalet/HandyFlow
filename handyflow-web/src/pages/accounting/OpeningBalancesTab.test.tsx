// @vitest-environment jsdom
import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

// Audit finding 1.5: financial year, opening balances, bank statement opening balances.
let perms = new Set<string>()
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
const get = vi.fn(), post = vi.fn(), put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: (...a: unknown[]) => put(...a) } }))
import OpeningBalancesTab from "./OpeningBalancesTab"

const setup = (over: Record<string, unknown> = {}) => ({ financialYearStartMonth: 1, currentFinancialYearStart: "2026-01-01", goLiveDate: null, takeOnDone: false,
  bankAccounts: [{ id: "b1", name: "Cheque", openingBalance: 0, openingBalanceDate: null, locked: false, lockedReason: null }], ...over })
const accounts = [{ id: "a-bank", accountCode: "1100", accountName: "Bank" }, { id: "a-eq", accountCode: "3010", accountName: "Owner's equity" }]
const route = (s: unknown) => get.mockImplementation((url: string) =>
  Promise.resolve({ data: { data: url.endsWith("/setup") ? s : accounts } }))
const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><OpeningBalancesTab /></QueryClientProvider>)

beforeEach(() => {
  perms = new Set(["ACCOUNTING_READ", "ACCOUNTING_ADMIN"])
  get.mockReset(); post.mockReset(); put.mockReset()
  post.mockResolvedValue({ data: {} }); put.mockResolvedValue({ data: {} })
})
afterEach(cleanup)

describe("OpeningBalancesTab", () => {
  it("only enables loading once the lines balance, then posts them", async () => {
    route(setup())
    show()
    await screen.findByLabelText("Account for line 1")
    fireEvent.change(screen.getByLabelText("Go-live date"), { target: { value: "2026-03-01" } })
    fireEvent.change(await screen.findByLabelText("Account for line 1"), { target: { value: "a-bank" } })
    fireEvent.change(screen.getByLabelText("Debit for line 1"), { target: { value: "1000" } })
    fireEvent.change(screen.getByLabelText("Account for line 2"), { target: { value: "a-eq" } })
    fireEvent.change(screen.getByLabelText("Credit for line 2"), { target: { value: "900" } })
    const button = screen.getByRole("button", { name: "Load opening balances" }) as HTMLButtonElement
    expect(button.disabled).toBe(true)
    expect(screen.getByTestId("take-on-problem").textContent).toBe("Out of balance by R 100.00")
    fireEvent.change(screen.getByLabelText("Credit for line 2"), { target: { value: "1000" } })
    expect(button.disabled).toBe(false)
    fireEvent.click(button)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/accounting/setup/take-on", {
      goLiveDate: "2026-03-01",
      lines: [{ accountId: "a-bank", debitAmount: 1000, creditAmount: null }, { accountId: "a-eq", debitAmount: null, creditAmount: 1000 }],
    }))
  })

  it("shows the server's reason when loading is refused", async () => {
    route(setup())
    post.mockRejectedValueOnce({ response: { data: { message: "The books are closed through 2026-03-31." } } })
    show()
    fireEvent.change(await screen.findByLabelText("Go-live date"), { target: { value: "2026-03-01" } })
    fireEvent.change(await screen.findByLabelText("Account for line 1"), { target: { value: "a-bank" } })
    fireEvent.change(screen.getByLabelText("Debit for line 1"), { target: { value: "5" } })
    fireEvent.change(screen.getByLabelText("Account for line 2"), { target: { value: "a-eq" } })
    fireEvent.change(screen.getByLabelText("Credit for line 2"), { target: { value: "5" } })
    fireEvent.click(screen.getByRole("button", { name: "Load opening balances" }))
    expect((await screen.findByRole("alert")).textContent).toMatch(/closed through/)
  })

  it("replaces the form with a note once the opening balances are loaded", async () => {
    route(setup({ takeOnDone: true, goLiveDate: "2026-03-01" }))
    show()
    expect((await screen.findByTestId("take-on-done")).textContent).toMatch(/1 March 2026/)
    expect(screen.queryByRole("button", { name: "Load opening balances" })).toBeNull()
  })

  it("saves the financial year and a bank opening balance, and locks a bank with statement lines", async () => {
    route(setup({ bankAccounts: [
      { id: "b1", name: "Cheque", openingBalance: 0, openingBalanceDate: null, locked: false, lockedReason: null },
      { id: "b2", name: "Savings", openingBalance: 10, openingBalanceDate: "2026-03-01", locked: true, lockedReason: "Statement lines already added" }] }))
    show()
    fireEvent.change(await screen.findByLabelText("Financial year start month"), { target: { value: "3" } })
    fireEvent.click(screen.getAllByRole("button", { name: "Save" })[0])
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/accounting/setup/financial-year", { startMonth: 3 }))
    fireEvent.change(screen.getByLabelText("Opening balance for Cheque"), { target: { value: "-250,50" } })
    fireEvent.click(screen.getAllByRole("button", { name: "Save" }).pop()!)
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/accounting/setup/bank-accounts/b1/opening-balance", { amount: -250.5 }))
    expect((screen.getByLabelText("Opening balance for Savings") as HTMLInputElement).disabled).toBe(true)
    expect(screen.getByText("Statement lines already added")).toBeTruthy()
  })

  it("is read-only without the administrator permission", async () => {
    perms = new Set(["ACCOUNTING_READ"])
    route(setup())
    show()
    await screen.findByText(/An accounting administrator can do this/)
    expect(screen.queryByRole("button", { name: "Save" })).toBeNull()
  })
})
