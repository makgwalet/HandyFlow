// @vitest-environment jsdom
import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

// Audit finding 1.9: the statement lines can be searched, filtered and paged instead of stopping at the latest 50.
let perms = new Set<string>()
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
const get = vi.fn()
const post = vi.fn()
const del = vi.fn()
const put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: (...a: unknown[]) => put(...a), delete: (...a: unknown[]) => del(...a) } }))
import BankAccountsTab from "./BankAccountsTab"

const bank = { id: "b1", bankName: "FNB", accountName: "Business Cheque", accountNumber: "620000", branchCode: "250655", accountType: "CURRENT",
  currency: "ZAR", currentBalance: 1000, active: true, accountId: "gl1", lowBalanceThreshold: null }
const tx = (id: string, description: string, over: Record<string, unknown> = {}) => ({ id, transactionDate: "2026-10-01", description, reference: "", amount: 100,
  transactionType: "CREDIT", balanceAfter: 100, reconciled: false, journalLineId: null, reconciledAt: null, reconcileKind: null, ...over })
const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><BankAccountsTab /></QueryClientProvider>)
const lastTxUrl = () => (get.mock.calls.map(c => String(c[0])).filter(u => /\/transactions(\?|$)/.test(u)).pop() ?? "")

beforeEach(() => {
  perms = new Set(["ACCOUNTING_READ", "ACCOUNTING_MANAGE"])
  get.mockReset(); post.mockReset(); del.mockReset(); put.mockReset()
  get.mockImplementation((url: string) => Promise.resolve({ data: { data:
    /\/transactions/.test(url) ? { content: [tx("t1", "Payment from Acme")], totalElements: 60 }
      : url.endsWith("/bank-accounts") ? [bank] : [] } }))
})
afterEach(cleanup)

const openBank = async () => { show(); fireEvent.click(await screen.findByText("Business Cheque")); await screen.findByText("Payment from Acme") }

describe("BankAccountsTab statement lines", () => {
  it("loads the first page of 25 and shows the total", async () => {
    await openBank()
    expect(lastTxUrl()).toBe("/api/v1/accounting/bank-accounts/b1/transactions?page=0&size=25")
    expect(screen.getByTestId("page-summary").textContent).toBe("1–25 of 60")
  })

  it("pages forward", async () => {
    await openBank()
    fireEvent.click(screen.getByLabelText("Next page"))
    await waitFor(() => expect(lastTxUrl()).toContain("page=1"))
  })

  it("sends the search, dates and matched state", async () => {
    await openBank()
    fireEvent.change(screen.getByLabelText("Search"), { target: { value: "acme" } })
    fireEvent.change(screen.getByLabelText("From date"), { target: { value: "2026-03-01" } })
    fireEvent.change(screen.getByLabelText("Reconciled"), { target: { value: "UNRECONCILED" } })
    await waitFor(() => expect(lastTxUrl()).toBe(
      "/api/v1/accounting/bank-accounts/b1/transactions?from=2026-03-01&q=acme&reconciled=UNRECONCILED&page=0&size=25"), { timeout: 2000 })
  })
})

// Audit section 2 / finding 1.7: a wrongly matched line can be un-matched and a wrongly imported line deleted.
describe("BankAccountsTab fixing a statement line", () => {
  const lines = (...rows: ReturnType<typeof tx>[]) => get.mockImplementation((url: string) => Promise.resolve({ data: { data:
    /\/transactions/.test(url) ? { content: rows, totalElements: rows.length } : url.endsWith("/bank-accounts") ? [bank] : [] } }))
  const open = async (text: string) => { show(); fireEvent.click(await screen.findByText("Business Cheque")); await screen.findByText(text) }

  it("offers delete on an unmatched line, asks first, then deletes and shows the restated balance", async () => {
    lines(tx("t1", "Imported by mistake"))
    del.mockResolvedValue({ data: { data: { ...bank, currentBalance: 900 } } })
    await open("Imported by mistake")
    expect(screen.queryByRole("button", { name: /Un-match/ })).toBeNull()
    fireEvent.click(screen.getByRole("button", { name: "Delete Imported by mistake" }))
    expect(del).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole("button", { name: "Yes, delete" }))
    await waitFor(() => expect(del).toHaveBeenCalledWith("/api/v1/accounting/bank-accounts/b1/transactions/t1"))
    await waitFor(() => expect(screen.getByText(/R\s*900/)).toBeTruthy())
  })

  it("Keep cancels the delete", async () => {
    lines(tx("t1", "Imported by mistake"))
    await open("Imported by mistake")
    fireEvent.click(screen.getByRole("button", { name: "Delete Imported by mistake" }))
    fireEvent.click(screen.getByRole("button", { name: "Keep" }))
    expect(del).not.toHaveBeenCalled()
    expect(screen.queryByRole("button", { name: "Yes, delete" })).toBeNull()
  })

  it("shows the server's reason when the delete is refused", async () => {
    lines(tx("t1", "Booked line", { reconciled: true, reconcileKind: "NEW_JOURNAL" }))
    del.mockRejectedValue({ response: { data: { message: "This statement line was matched by creating a journal for it. Reverse that journal first, then delete the line" } } })
    await open("Booked line")
    fireEvent.click(screen.getByRole("button", { name: "Delete Booked line" }))
    fireEvent.click(screen.getByRole("button", { name: "Yes, delete" }))
    expect((await screen.findByRole("alert")).textContent).toContain("Reverse that journal first")
    expect(screen.queryByRole("button", { name: "Yes, delete" })).toBeNull()
  })

  it("offers un-match, not delete, on a line matched to an existing journal line", async () => {
    lines(tx("t2", "Matched receipt", { reconciled: true, reconcileKind: "MATCHED", journalLineId: "jl1" }))
    post.mockResolvedValue({ data: { data: {} } })
    await open("Matched receipt")
    expect(screen.queryByRole("button", { name: /^Delete/ })).toBeNull()
    fireEvent.click(screen.getByRole("button", { name: "Un-match Matched receipt" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/accounting/bank-accounts/b1/transactions/t2/unreconcile"))
  })

  it("a line booked by a new journal can be neither un-matched nor deleted without the server's say-so: only delete is offered", async () => {
    lines(tx("t3", "Rule booked", { reconciled: true, reconcileKind: "RULE" }))
    await open("Rule booked")
    expect(screen.queryByRole("button", { name: /Un-match/ })).toBeNull()
    expect(screen.getByRole("button", { name: "Delete Rule booked" })).toBeTruthy()
  })

  it("offers Undo booking on a line booked by a journal or a rule, posts it, and shows the server's message", async () => {
    lines(tx("t3", "Rule booked", { reconciled: true, reconcileKind: "RULE" }), tx("t4", "Person booked", { reconciled: true, reconcileKind: "NEW_JOURNAL" }))
    post.mockResolvedValue({ data: { data: { outcome: "REVERSAL_DRAFTED", message: "Reversal JE-2026-00012 is drafted. Once someone else posts it, press Undo booking again to free this line." } } })
    await open("Rule booked")
    expect(screen.getAllByRole("button", { name: /^Undo booking/ }).length).toBe(2)
    fireEvent.click(screen.getByRole("button", { name: "Undo booking Rule booked" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/accounting/bank-accounts/b1/transactions/t3/undo-booking"))
    expect((await screen.findByRole("status")).textContent).toContain("JE-2026-00012")
  })

  it("shows the server's reason when undoing is refused", async () => {
    lines(tx("t3", "Rule booked", { reconciled: true, reconcileKind: "RULE" }))
    post.mockRejectedValue({ response: { data: { message: "A reversal of this journal is already waiting to be posted" } } })
    await open("Rule booked")
    fireEvent.click(screen.getByRole("button", { name: "Undo booking Rule booked" }))
    expect((await screen.findByRole("alert")).textContent).toContain("already waiting")
    expect(screen.queryByRole("status")).toBeNull()
  })

  it("does not offer Undo booking on an unmatched line, a line matched to a journal line, or without the manage permission", async () => {
    lines(tx("t1", "Plain"), tx("t2", "Matched receipt", { reconciled: true, reconcileKind: "MATCHED" }))
    await open("Plain")
    expect(screen.queryByRole("button", { name: /Undo booking/ })).toBeNull()
    cleanup(); perms = new Set(["ACCOUNTING_READ"])
    lines(tx("t3", "Rule booked", { reconciled: true, reconcileKind: "RULE" }))
    await open("Rule booked")
    expect(screen.queryByRole("button", { name: /Undo booking/ })).toBeNull()
  })

  it("offers neither without the manage permission", async () => {
    perms = new Set(["ACCOUNTING_READ"])
    lines(tx("t1", "Imported by mistake"), tx("t2", "Matched receipt", { reconciled: true, reconcileKind: "MATCHED" }))
    await open("Imported by mistake")
    expect(screen.queryByRole("button", { name: /^Delete/ })).toBeNull()
    expect(screen.queryByRole("button", { name: /Un-match/ })).toBeNull()
  })
})

// A statement file with a Balance column: the server compares it with the books and says where they differ.
describe("BankAccountsTab import warnings", () => {
  it("shows what the server found when the statement's balance and the books differ", async () => {
    post.mockResolvedValue({ data: { data: { imported: 2, skippedDuplicates: 0, failed: 0, errors: [], newBalance: 1450,
      warnings: ["Row 3: the statement says the balance is 1500.00 but the books have 1450.00 after this line (the statement is 50.00 higher)"] } } })
    show(); fireEvent.click(await screen.findByText("Business Cheque")); await screen.findByText("Payment from Acme")
    fireEvent.click(screen.getByRole("button", { name: /Import CSV/ }))
    const file = new File(["Date,Description,Reference,Amount,Balance\n2026-10-01,A,,100,100\n"], "s.csv", { type: "text/csv" })
    fireEvent.change(document.querySelector('input[type="file"]') as HTMLInputElement, { target: { files: [file] } })
    fireEvent.click(await screen.findByRole("button", { name: /^Import s\.csv/ }))
    const box = await screen.findByLabelText("Import warnings")
    expect(box.textContent).toContain("Row 3")
    expect(box.textContent).toMatch(/do not all agree/)
  })
})

describe("BankAccountsTab import column mapping", () => {
  beforeEach(() => { window.localStorage.clear() })
  afterEach(() => { window.localStorage.clear() })
  const upload = (text: string) => {
    const file = new File([text], "bank.csv", { type: "text/csv" })
    fireEvent.change(document.querySelector('input[type="file"]') as HTMLInputElement, { target: { files: [file] } })
  }
  const openImport = async () => { await openBank(); fireEvent.click(screen.getByRole("button", { name: /Import CSV/ })) }

  it("reads a bank's own layout, previews it, and sends the standard layout", async () => {
    post.mockResolvedValue({ data: { data: { imported: 2, skippedDuplicates: 0, failed: 0, errors: [], newBalance: 0 } } })
    await openImport()
    upload("Date;Details;Debit;Credit;Balance\n2026-10-01;Rent;5 000,00;;10 000,00\n2026-10-02;EFT in;;1 500,00;11 500,00\n2026-10-03;Bad;abc;;\n")
    expect(await screen.findByText(/2 lines ready to import/)).toBeTruthy()
    expect(screen.getByText(/1 left out/)).toBeTruthy()
    expect(screen.getByText("Row 4: the amount is not a number")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /^Import bank\.csv/ }))
    await waitFor(() => expect(post).toHaveBeenCalled())
    const sent = atob((post.mock.calls[0][1] as { csvBase64: string }).csvBase64)
    expect(sent).toBe("Date,Description,Reference,Amount,Balance\r\n2026-10-01,Rent,,-5000.00,10000.00\r\n2026-10-02,EFT in,,1500.00,11500.00\r\n")
  })

  it("imports an OFX file the same way, and shows what was left out", async () => {
    post.mockResolvedValue({ data: { data: { imported: 1, skippedDuplicates: 0, failed: 0, errors: [], newBalance: 0 } } })
    await openImport()
    upload("OFXHEADER:100\n<OFX><STMTTRN><DTPOSTED>20261015<TRNAMT>-50.00<FITID>1<NAME>Shop</STMTTRN><STMTTRN><DTPOSTED>x<TRNAMT>1</STMTTRN></OFX>")
    expect(await screen.findByText(/1 line ready to import/)).toBeTruthy()
    expect(screen.getByRole("note").textContent).toContain("1 transaction in the file had no readable date or amount")
    fireEvent.click(screen.getByRole("button", { name: /^Import bank\.csv/ }))
    await waitFor(() => expect(post).toHaveBeenCalled())
    expect(atob((post.mock.calls[0][1] as { csvBase64: string }).csvBase64)).toBe("Date,Description,Reference,Amount\r\n2026-10-15,Shop,1,-50.00\r\n")
  })

  it("asks which account to import from an OFX file that holds two, and sends only that account's lines", async () => {
    post.mockResolvedValue({ data: { data: { imported: 1, skippedDuplicates: 0, failed: 0, errors: [], newBalance: 0 } } })
    await openImport()
    upload("OFXHEADER:100\n<OFX><STMTRS><ACCTID>111<STMTTRN><DTPOSTED>20261001<TRNAMT>-10.00<FITID>a<NAME>Shop</STMTTRN></STMTRS>"
      + "<STMTRS><ACCTID>222<STMTTRN><DTPOSTED>20261003<TRNAMT>-99.00<FITID>b<NAME>Rent</STMTTRN></STMTRS></OFX>")
    const pick = (await screen.findByLabelText("Account in this file")) as HTMLSelectElement
    expect(screen.getByRole("note").textContent).toContain("holds 2 accounts")
    expect((screen.getByRole("button", { name: /^Import bank\.csv/ }) as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(pick, { target: { value: "222" } })
    expect(await screen.findByText(/1 line ready to import/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /^Import bank\.csv/ }))
    await waitFor(() => expect(post).toHaveBeenCalled())
    expect(atob((post.mock.calls[0][1] as { csvBase64: string }).csvBase64)).toBe("Date,Description,Reference,Amount\r\n2026-10-03,Rent,b,-99.00\r\n")
  })

  it("remembers the columns chosen for a layout and uses them next time", async () => {
    post.mockResolvedValue({ data: { data: { imported: 1, skippedDuplicates: 0, failed: 0, errors: [], newBalance: 0 } } })
    window.localStorage.clear()
    await openImport()
    upload("When,What,How much\n2026-10-01,x,5\n")
    fireEvent.change(await screen.findByLabelText("Date"), { target: { value: "0" } })
    fireEvent.change(screen.getByLabelText("Description"), { target: { value: "1" } })
    fireEvent.change(screen.getByLabelText("Amount (signed)"), { target: { value: "2" } })
    fireEvent.click(await screen.findByRole("button", { name: /^Import bank\.csv/ }))
    await waitFor(() => expect(post).toHaveBeenCalled())
    fireEvent.click(await screen.findByRole("button", { name: "Done" }))
    fireEvent.click(screen.getByRole("button", { name: /Import CSV/ }))
    upload("When,What,How much\n2026-10-02,y,7\n")
    expect(await screen.findByText(/1 line ready to import/)).toBeTruthy()
    expect((screen.getByLabelText("Amount (signed)") as HTMLSelectElement).value).toBe("2")
    window.localStorage.clear()
  })

  it("will not import until the date and amount columns are chosen", async () => {
    await openImport()
    upload("When,What,How much\n2026-10-01,x,5\n")
    expect((await screen.findByRole("alert")).textContent).toContain("Date")
    expect((screen.getByRole("button", { name: /^Import bank\.csv/ }) as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Date"), { target: { value: "0" } })
    fireEvent.change(screen.getByLabelText("Description"), { target: { value: "1" } })
    fireEvent.change(screen.getByLabelText("Amount (signed)"), { target: { value: "2" } })
    expect(await screen.findByText(/1 line ready to import/)).toBeTruthy()
    expect((screen.getByRole("button", { name: /^Import bank\.csv/ }) as HTMLButtonElement).disabled).toBe(false)
  })
})

describe("BankAccountsTab edit and close", () => {
  it("saves corrected details", async () => {
    put.mockResolvedValue({ data: { data: bank } })
    show(); await screen.findByText("Business Cheque")
    fireEvent.click(screen.getByRole("button", { name: "Edit" }))
    fireEvent.change(screen.getByDisplayValue("Business Cheque"), { target: { value: "Main cheque" } })
    fireEvent.click(screen.getByRole("button", { name: "Save" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/accounting/bank-accounts/b1",
      expect.objectContaining({ accountName: "Main cheque", accountNumber: "620000" })))
  })

  it("shows why an account cannot be closed", async () => {
    post.mockRejectedValue({ response: { data: { message: "2 statement lines are not reconciled yet. Reconcile or delete them first" } } })
    show(); await screen.findByText("Business Cheque")
    fireEvent.click(screen.getByRole("button", { name: "Close account" }))
    expect((await screen.findByRole("alert")).textContent).toContain("2 statement lines are not reconciled")
    expect(post).toHaveBeenCalledWith("/api/v1/accounting/bank-accounts/b1/close")
  })

  it("lists closed accounts on request, with Reopen instead of Edit", async () => {
    get.mockImplementation((url: string) => Promise.resolve({ data: { data: url.endsWith("/bank-accounts") ? [{ ...bank, active: false }] : [] } }))
    post.mockResolvedValue({ data: { data: bank } })
    show(); await screen.findByText("Business Cheque")
    fireEvent.click(screen.getByLabelText(/Show closed accounts/))
    await waitFor(() => expect(get).toHaveBeenCalledWith("/api/v1/accounting/bank-accounts", { params: { includeClosed: true } }))
    expect(screen.queryByRole("button", { name: "Edit" })).toBeNull()
    fireEvent.click(await screen.findByRole("button", { name: "Reopen" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/accounting/bank-accounts/b1/reopen"))
  })

  it("hides the buttons from people who cannot manage accounting", async () => {
    perms = new Set(["ACCOUNTING_READ"])
    show(); await screen.findByText("Business Cheque")
    expect(screen.queryByRole("button", { name: "Edit" })).toBeNull()
    expect(screen.queryByRole("button", { name: "Close account" })).toBeNull()
  })
})
