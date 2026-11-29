// @vitest-environment jsdom
import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

let perms = new Set<string>()
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
const get = vi.fn(), post = vi.fn(), put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: (...a: unknown[]) => put(...a) } }))
import ChartOfAccountsTab from "./ChartOfAccountsTab"

const acc = (id: string, code: string, name: string, over: Record<string, unknown> = {}) => ({ id, accountCode: code, accountName: name, accountType: "EXPENSE",
  accountSubtype: "OPERATING", isSystem: false, active: true, openingBalance: 0, debit: 0, credit: 0, balance: 0, description: null, ...over })
const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ChartOfAccountsTab /></QueryClientProvider>)

beforeEach(() => {
  perms = new Set(["ACCOUNTING_READ", "ACCOUNTING_MANAGE", "ACCOUNTING_ADMIN"])
  get.mockReset(); post.mockReset(); put.mockReset()
  get.mockResolvedValue({ data: { data: [
    acc("a1", "4000", "Revenue", { accountType: "INCOME", isSystem: true, credit: 500, balance: -500 }),
    acc("a2", "5100", "Rent"),
    acc("a3", "5200", "Old petrol", { active: false }),
  ] } })
})
afterEach(cleanup)

describe("ChartOfAccountsTab", () => {
  it("lists active accounts with balances, hiding switched-off ones until asked", async () => {
    show()
    expect(await screen.findByText("Rent")).toBeTruthy()
    expect(get).toHaveBeenCalledWith("/api/v1/accounting/accounts/balances")
    expect(screen.getByText(/R 500,00 Cr/)).toBeTruthy()
    expect(screen.queryByText("Old petrol")).toBeNull()
    fireEvent.click(screen.getByLabelText(/Show switched-off/))
    expect(screen.getByText("Old petrol")).toBeTruthy()
    expect(screen.getByText("SWITCHED OFF")).toBeTruthy()
  })

  it("edits an account and sends the form", async () => {
    put.mockResolvedValue({ data: {} })
    show(); fireEvent.click(await screen.findByLabelText("Edit Rent"))
    fireEvent.change(screen.getByLabelText("Name"), { target: { value: "Rent and rates" } })
    fireEvent.click(screen.getByRole("button", { name: "Save" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/accounting/accounts/a2", expect.objectContaining({ accountName: "Rent and rates", accountCode: "5100", accountType: "EXPENSE" })))
  })

  it("shows the server's reason when a save is refused", async () => {
    put.mockRejectedValue({ response: { data: { message: "Account code '5200' is already used by another account" } } })
    show(); fireEvent.click(await screen.findByLabelText("Edit Rent"))
    fireEvent.click(screen.getByRole("button", { name: "Save" }))
    expect((await screen.findByRole("alert")).textContent).toContain("already used")
  })

  it("a standard account keeps its code and type fixed; an account with figures keeps its type fixed", async () => {
    show(); fireEvent.click(await screen.findByLabelText("Edit Revenue"))
    expect((screen.getByLabelText("Code") as HTMLInputElement).disabled).toBe(true)
    expect((screen.getByLabelText("Type") as HTMLSelectElement).disabled).toBe(true)
    expect(screen.getByLabelText("Name")).toBeTruthy()
    cleanup()
    get.mockResolvedValue({ data: { data: [acc("a2", "5100", "Rent", { debit: 10, balance: 10 })] } })
    show(); fireEvent.click(await screen.findByLabelText("Edit Rent"))
    expect((screen.getByLabelText("Code") as HTMLInputElement).disabled).toBe(false)
    expect((screen.getByLabelText("Type") as HTMLSelectElement).disabled).toBe(true)
  })

  it("asks before switching off, then switches off; a refusal shows the reason", async () => {
    post.mockRejectedValueOnce({ response: { data: { message: "This account still has a balance of 10.00. Move it with a journal first" } } })
    show(); fireEvent.click(await screen.findByLabelText("Switch off Rent"))
    expect(post).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole("button", { name: "Yes, switch off" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/accounting/accounts/a2/deactivate"))
    expect((await screen.findByRole("alert")).textContent).toContain("still has a balance")
  })

  it("does not offer to switch off a standard account, and offers Switch on for a switched-off one", async () => {
    show(); await screen.findByText("Rent")
    expect(screen.queryByLabelText("Switch off Revenue")).toBeNull()
    fireEvent.click(screen.getByLabelText(/Show switched-off/))
    post.mockResolvedValue({ data: {} })
    fireEvent.click(screen.getByLabelText("Switch on Old petrol"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/accounting/accounts/a3/activate"))
  })

  it("offers no edit or switch controls without ACCOUNTING_ADMIN", async () => {
    perms = new Set(["ACCOUNTING_READ", "ACCOUNTING_MANAGE"])
    show(); await screen.findByText("Rent")
    expect(screen.queryByLabelText("Edit Rent")).toBeNull()
    expect(screen.queryByLabelText("Switch off Rent")).toBeNull()
  })
})
