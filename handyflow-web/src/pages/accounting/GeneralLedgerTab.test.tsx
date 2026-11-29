// @vitest-environment jsdom
import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a) } }))
import GeneralLedgerTab from "./GeneralLedgerTab"

const ledger = { accountCode: "1000", accountName: "Bank", accountType: "ASSET", active: false, from: "2026-01-01", to: "2026-01-31",
  broughtForward: 100, totalDebit: 50, totalCredit: 0, closing: 150,
  lines: [{ journalEntryId: "a", entryNumber: "JE-7", entryDate: "2026-01-02", description: "Sale", lineDescription: null, debit: 50, credit: null, balance: 150 }] }

const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><GeneralLedgerTab /></QueryClientProvider>)

beforeEach(() => {
  get.mockReset()
  get.mockImplementation((url: string) => url.endsWith("/accounts/balances")
    ? Promise.resolve({ data: { data: [{ id: "x", accountCode: "1000", accountName: "Bank", active: false }] } })
    : Promise.resolve({ data: { data: ledger } }))
})
afterEach(cleanup)

describe("GeneralLedgerTab", () => {
  it("asks for an account before running", async () => {
    show()
    fireEvent.click(screen.getByText("Run"))
    expect((await screen.findByRole("alert")).textContent).toContain("Choose an account")
  })

  it("lists switched-off accounts too and shows brought forward, postings and closing balance", async () => {
    show()
    await screen.findByText(/1000 · Bank \(switched off\)/)
    fireEvent.change(screen.getByLabelText("Account"), { target: { value: "1000" } })
    fireEvent.click(screen.getByText("Run"))
    await waitFor(() => expect(screen.getByText("JE-7")).toBeTruthy())
    expect(get).toHaveBeenCalledWith("/api/v1/accounting/reports/general-ledger", { params: { accountCode: "1000", from: expect.any(String), to: expect.any(String) } })
    expect(screen.getByText("Brought forward")).toBeTruthy()
    expect(screen.getByText(/R 100,00 Dr/)).toBeTruthy()
    expect(screen.getAllByText(/R 150,00 Dr/).length).toBeGreaterThan(0)
  })

  it("shows the server's reason when the report is refused", async () => {
    get.mockImplementation((url: string) => url.endsWith("/accounts/balances")
      ? Promise.resolve({ data: { data: [{ id: "x", accountCode: "1000", accountName: "Bank", active: true }] } })
      : Promise.reject({ response: { data: { message: "Choose a shorter period" } } }))
    show()
    await screen.findByText(/1000 · Bank/)
    fireEvent.change(screen.getByLabelText("Account"), { target: { value: "1000" } })
    fireEvent.click(screen.getByText("Run"))
    expect((await screen.findByRole("alert")).textContent).toBe("Choose a shorter period")
  })
  it("shows the year-end transfer row and does not count it as a posting", async () => {
    const withTransfer = { ...ledger, accountCode: "4000", accountName: "Sales", accountType: "INCOME", active: true, closing: -40, totalDebit: 0, totalCredit: 140,
      broughtForward: 0, lines: [
        { journalEntryId: "a", entryNumber: "JE-1", entryDate: "2025-12-20", description: "Sale", lineDescription: null, debit: null, credit: 100, balance: -100 },
        { journalEntryId: null, entryNumber: null, entryDate: "2025-12-31", description: "Transferred to retained earnings", lineDescription: null, debit: 100, credit: null, balance: 0 },
        { journalEntryId: "b", entryNumber: "JE-2", entryDate: "2026-01-05", description: "Sale", lineDescription: null, debit: null, credit: 40, balance: -40 }] }
    get.mockImplementation((url: string) => url.endsWith("/accounts/balances")
      ? Promise.resolve({ data: { data: [{ id: "x", accountCode: "4000", accountName: "Sales", active: true }] } })
      : Promise.resolve({ data: { data: withTransfer } }))
    show()
    await screen.findByText(/4000 · Sales/)
    fireEvent.change(screen.getByLabelText("Account"), { target: { value: "4000" } })
    fireEvent.click(screen.getByText("Run"))
    expect(await screen.findByText("Transferred to retained earnings")).toBeTruthy()
    expect(screen.getByText(/2 postings/)).toBeTruthy()
  })
})
