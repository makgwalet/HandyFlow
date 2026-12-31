// @vitest-environment jsdom
import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter } from "react-router-dom"

// Bookkeeping part 2: accounts, journals, time, agreements, invoices, client portal.
let perms = new Set<string>()
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p),
  usePermissions: (ps: string[], mode: 'any' | 'all' = 'any') => { const f = ((p: string) => perms.has(p)) as (p: string) => boolean; return mode === 'all' ? ps.every(f) : ps.some(f) } }))
const get = vi.fn(), post = vi.fn(), put = vi.fn(), del = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: any[]) => get(...a), post: (...a: any[]) => post(...a), put: (...a: any[]) => put(...a), delete: (...a: any[]) => del(...a) } }))
import AccountsTab from "./AccountsTab"
import JournalsTab from "./JournalsTab"
import TimeTab from "./TimeTab"
import AgreementsTab from "./AgreementsTab"
import InvoicesTab from "./InvoicesTab"
import PortalUsersTab from "./PortalUsersTab"

const ok = (data: any) => Promise.resolve({ data: { data } })
const clients = [{ id: "c1", clientCode: "BK-1", tradingName: "Acme Traders", status: "ACTIVE" }]
const accounts = [{ id: "a1", accountCode: "1000", accountName: "Bank", accountType: "ASSET", system: true, openingBalance: 0 }, { id: "a2", accountCode: "4000", accountName: "Sales", accountType: "INCOME", system: true, openingBalance: 0 }]
const journals = [{ id: "j1", entryNumber: "J-1", entryDate: "2026-10-01", description: "Draft rent", reference: null, entryType: "MANUAL", status: "DRAFT", totalDebit: 500, totalCredit: 500, lines: [{ id: "l1", accountId: "a1", description: null, debitAmount: 500, creditAmount: 0 }] }]
const time = [{ id: "t1", practitionerName: "Sam", entryDate: "2026-10-02", activityType: "VAT", description: "VAT201", hours: 2, hourlyRate: 850, lineTotal: 1700, billable: true, status: "UNBILLED", invoiceId: null }]
const agreements = [{ id: "g1", billingType: "RETAINER", monthlyFee: 1500, hourlyRate: null, startDate: "2026-01-01", endDate: null, status: "ACTIVE" }]
const invoices = [{ id: "i0", invoiceNumber: "BKI-1", periodStart: "2026-08-01", periodEnd: "2026-08-31", issueDate: "2026-09-01", dueDate: "2026-10-01", total: 1500, amountPaid: 0, balance: 1500, status: "DRAFT" },
  { id: "i1", invoiceNumber: "BKI-2", periodStart: "2026-09-01", periodEnd: "2026-09-30", issueDate: "2026-10-01", dueDate: "2026-10-31", total: 1500, amountPaid: 500, balance: 1000, status: "PARTIAL" }]
const grants = [{ id: "p1", inviteEmail: "jo@acme.test", status: "ACTIVE", acceptedAt: "2026-09-01T08:00:00Z", invitedAt: "2026-08-30T08:00:00Z" }]

const show = (ui: React.ReactElement) => render(
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={["/bookkeeping/x?client=c1"]}>{ui}</MemoryRouter></QueryClientProvider>)

beforeEach(() => {
  perms = new Set(["BOOKKEEPING_READ", "BOOKKEEPING_MANAGE", "BOOKKEEPING_ADMIN"])
  get.mockReset(); post.mockReset(); put.mockReset(); del.mockReset()
  get.mockImplementation((url: string) =>
    url.endsWith("/payments") ? Promise.resolve({ data: { posts: true, secondPersonAbove: 0, bankAccounts: [], payments: [] } })
    : url.includes("/journal-entries") ? ok({ content: journals })
    : url.includes("/time-entries/unbilled") ? ok(time)
    : url.includes("/time-entries") ? ok({ content: time })
    : url.includes("/service-agreements") ? ok({ content: agreements })
    : url.includes("/invoices") ? ok({ content: invoices })
    : url.includes("/portal-users") ? ok(grants)
    : url.includes("/accounts") ? ok(accounts)
    : url.includes("/clients") ? ok({ content: clients })
    : ok([]))
  post.mockResolvedValue({ data: { data: {} } })
})
afterEach(cleanup)

describe("Chart setup", () => {
  const tpl = [{ id: "RETAIL", name: "Retail and trading", accounts: 12 }]
  const check = { toAdd: [{ code: "4020", name: "Sales - Online", type: "REVENUE", subtype: "OPERATING_REVENUE" }], alreadyThere: ["4010"], problems: [] }
  const open = async () => { show(<AccountsTab />); await screen.findByText("Sales"); fireEvent.click(screen.getByText(/Set up the chart from a template/)) }
  beforeEach(() => {
    const base = get.getMockImplementation()!
    get.mockImplementation((url: string) => url.includes("/chart/templates") ? ok(tpl) : base(url))
  })
  it("previews a template then adds it", async () => {
    post.mockImplementation((url: string) => url.endsWith("/preview") ? ok(check) : ok({ added: 1, alreadyThere: ["4010"] }))
    await open()
    await screen.findByText(/Retail and trading \(12\)/)
    fireEvent.change(screen.getByLabelText("Starter chart"), { target: { value: "RETAIL" } })
    fireEvent.click(screen.getByText("See what would be added"))
    await screen.findByText("Sales - Online")
    expect(post.mock.calls[0][1]).toEqual({ templateId: "RETAIL" })
    fireEvent.click(screen.getByText("Add these accounts"))
    await screen.findByText(/Added 1 account\./)
  })
  it("sends an imported list and shows the server's problems without allowing the add", async () => {
    post.mockResolvedValue({ data: { data: { toAdd: [], alreadyThere: [], problems: ["Row 1 (7000): could not tell the account type from \"Mystery\"."] } } })
    await open()
    fireEvent.change(await screen.findByLabelText("Chart list"), { target: { value: "Code,Name,Type\n7000,Depreciation,Mystery" } })
    fireEvent.click(screen.getByText("See what would be added"))
    await screen.findByText(/could not tell the account type/)
    expect(post.mock.calls[0][1].rows[0]).toEqual({ code: "7000", name: "Depreciation", type: "Mystery", subtype: null })
    expect((screen.getByText("Add these accounts") as HTMLButtonElement).disabled).toBe(true)
  })
  it("is not offered to someone who can only read", async () => {
    perms = new Set(["BOOKKEEPING_READ"])
    show(<AccountsTab />)
    await screen.findByText("Sales")
    expect(screen.queryByText(/Set up the chart from a template/)).toBeNull()
  })
})

describe("AccountsTab", () => {
  it("adds a custom account", async () => {
    show(<AccountsTab />)
    await screen.findByText("Sales")
    fireEvent.change(screen.getByLabelText("Account code"), { target: { value: "6500" } })
    fireEvent.change(screen.getByLabelText("Account name"), { target: { value: "Petty cash" } })
    fireEvent.click(screen.getByText("Add"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/accounts", expect.objectContaining({ accountCode: "6500", accountName: "Petty cash", accountType: "EXPENSE" })))
  })
  it("adds an income account as Revenue, the type the rest of Bookkeeping uses, and shows an older Income account as Income", async () => {
    show(<AccountsTab />)
    await screen.findByText("Sales")
    fireEvent.change(screen.getByLabelText("Account code"), { target: { value: "4200" } })
    fireEvent.change(screen.getByLabelText("Account name"), { target: { value: "Consulting fees" } })
    fireEvent.change(screen.getByLabelText("Account type"), { target: { value: "REVENUE" } })
    fireEvent.click(screen.getByText("Add"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/accounts", expect.objectContaining({ accountCode: "4200", accountType: "REVENUE" })))
    expect(screen.getAllByText("Income").length).toBeGreaterThan(0)
  })
})

describe("JournalsTab", () => {
  it("only saves a balanced journal", async () => {
    show(<JournalsTab />)
    await screen.findByText("Draft rent")
    const save = screen.getByText("Save as draft") as HTMLButtonElement
    fireEvent.change(screen.getByLabelText("Line 1 account"), { target: { value: "a1" } })
    fireEvent.change(screen.getByLabelText("Line 1 debit"), { target: { value: "300" } })
    fireEvent.change(screen.getByLabelText("Line 2 account"), { target: { value: "a2" } })
    fireEvent.change(screen.getByLabelText("Line 2 credit"), { target: { value: "250" } })
    expect(screen.getByText(/differ by/)).toBeTruthy()
    fireEvent.click(save)
    expect(post).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText("Line 2 credit"), { target: { value: "300" } })
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/journal-entries", expect.objectContaining({
      clientId: "c1", entryType: "MANUAL", lines: [expect.objectContaining({ accountId: "a1", debitAmount: 300, creditAmount: 0 }), expect.objectContaining({ accountId: "a2", debitAmount: 0, creditAmount: 300 })] })))
  })
  it("posts a draft", async () => {
    show(<JournalsTab />)
    await screen.findByText("Draft rent")
    fireEvent.click(screen.getByText("Post"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/journal-entries/j1/post"))
  })
  it("read-only users cannot post or create", async () => {
    perms = new Set(["BOOKKEEPING_READ"])
    show(<JournalsTab />)
    await screen.findByText("Draft rent")
    expect(screen.queryByText("Post")).toBeNull()
    expect(screen.queryByText("Save as draft")).toBeNull()
  })
})

describe("TimeTab", () => {
  it("shows what is still to bill and logs time", async () => {
    show(<TimeTab />)
    await screen.findByText(/VAT201/)
    expect(screen.getByText(/Still to bill/).textContent).toMatch(/1[\s ,]?700/)
    fireEvent.change(screen.getByLabelText("Hours"), { target: { value: "1.5" } })
    fireEvent.change(screen.getByLabelText("Hourly rate"), { target: { value: "850" } })
    fireEvent.click(screen.getByText("Log"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/time-entries", expect.objectContaining({ clientId: "c1", hours: 1.5, hourlyRate: 850, billable: true, activityType: "BOOKKEEPING" })))
  })
  it("writes an entry off", async () => {
    show(<TimeTab />)
    await screen.findByText(/VAT201/)
    fireEvent.click(screen.getByText("Write off"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/time-entries/t1/write-off"))
  })
})

describe("AgreementsTab", () => {
  it("asks for the fee that matches the type", async () => {
    show(<AgreementsTab />)
    await screen.findByText("Monthly retainer", { selector: "td" })
    const add = screen.getByText("Add") as HTMLButtonElement
    fireEvent.click(add)
    expect(post).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText("Billing type"), { target: { value: "TIME_AND_MATERIALS" } })
    fireEvent.change(screen.getByLabelText("Hourly rate"), { target: { value: "900" } })
    expect(add.disabled).toBe(false)
    fireEvent.click(add)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/service-agreements", expect.objectContaining({ clientId: "c1", billingType: "TIME_AND_MATERIALS", monthlyFee: null, hourlyRate: 900 })))
  })
})

describe("InvoicesTab", () => {
  it("generates for the chosen period and sends a draft", async () => {
    show(<InvoicesTab />)
    await screen.findByText("BKI-1")
    fireEvent.change(screen.getByLabelText("Period from"), { target: { value: "2026-09-01" } })
    fireEvent.change(screen.getByLabelText("Period to"), { target: { value: "2026-09-30" } })
    fireEvent.click(screen.getByText("Generate"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/invoices/generate", { periodStart: "2026-09-01", periodEnd: "2026-09-30" }))
    fireEvent.click(screen.getByText("Send"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/invoices/i0/send"))
  })
  it("will not take more than is owing", async () => {
    show(<InvoicesTab />)
    await screen.findByText("BKI-2")
    fireEvent.click(screen.getByText("Record payment"))
    fireEvent.change(await screen.findByLabelText(/Amount received/), { target: { value: "1200" } })
    expect(screen.getByText(/more than the/)).toBeTruthy()
    expect((screen.getByText("Save payment") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText(/Amount received/), { target: { value: "1000" } })
    fireEvent.click(screen.getByText("Save payment"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/invoices/i1/payments", expect.objectContaining({ amount: 1000, bankAccountId: null })))
  })
  it("only an administrator can generate, send or take payment", async () => {
    perms = new Set(["BOOKKEEPING_READ", "BOOKKEEPING_MANAGE"])
    show(<InvoicesTab />)
    await screen.findByText("BKI-1")
    expect(screen.queryByText("Generate")).toBeNull()
    expect(screen.queryByText("Send")).toBeNull()
    expect(screen.queryByText("Record payment")).toBeNull()
  })
})

describe("PortalUsersTab", () => {
  it("invites only a plausible email address", async () => {
    show(<PortalUsersTab />)
    await screen.findByText("jo@acme.test")
    const send = screen.getByText("Send invite") as HTMLButtonElement
    fireEvent.change(screen.getByLabelText("Email address"), { target: { value: "nobody" } })
    expect(send.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Email address"), { target: { value: "new@acme.test" } })
    fireEvent.click(send)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/portal-users", { clientId: "c1", email: "new@acme.test" }))
  })
  it("removes access after confirming", async () => {
    vi.spyOn(window, "confirm").mockReturnValue(true)
    show(<PortalUsersTab />)
    await screen.findByText("jo@acme.test")
    fireEvent.click(screen.getByText("Remove access"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/portal-users/p1/revoke"))
  })
})

describe("Reversing a journal", () => {
  const line = { id: "l9", accountId: "a1", description: null, debitAmount: 500, creditAmount: 0 }
  const posted = (o: any) => ({ id: "j2", entryNumber: "J-2", entryDate: "2026-10-01", description: "Rent", reference: null, entryType: "MANUAL", status: "POSTED", totalDebit: 500, totalCredit: 500, lines: [line], ...o })
  const withJournals = (list: any[]) => get.mockImplementation(((orig: any) => (url: string) => url.includes("/journal-entries") ? ok({ content: list }) : orig(url))(get.getMockImplementation()))

  it("reverses a posted journal with a reason", async () => {
    withJournals([posted({})])
    post.mockResolvedValueOnce({ data: { data: { entryNumber: "J-3" } } })
    show(<JournalsTab />)
    fireEvent.click(await screen.findByText("Reverse"))
    const go = screen.getByText("Reverse journal") as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Why it is being reversed"), { target: { value: "Posted to the wrong client" } })
    fireEvent.click(go)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/journal-entries/j2/reverse", { date: null, reason: "Posted to the wrong client" }))
    await screen.findByText(/The reversal is journal J-3/)
  })
  it("shows how a journal and its reversal are linked and offers no second reversal", async () => {
    withJournals([posted({ reversedByEntryId: "j3" }), posted({ id: "j3", entryNumber: "J-3", reversesEntryId: "j2" })])
    show(<JournalsTab />)
    await screen.findByText("Reversed by J-3")
    expect(screen.getByText("Reversal of J-2")).toBeTruthy()
    expect(screen.queryByText("Reverse")).toBeNull()
  })
  it("shows the server's reason when it refuses", async () => {
    withJournals([posted({})])
    post.mockRejectedValueOnce({ response: { data: { message: "A bank line is matched to this journal. Unmatch the bank line first, then reverse the journal." } } })
    show(<JournalsTab />)
    fireEvent.click(await screen.findByText("Reverse"))
    fireEvent.change(screen.getByLabelText("Why it is being reversed"), { target: { value: "Posted to the wrong client" } })
    fireEvent.click(screen.getByText("Reverse journal"))
    await screen.findByText(/Unmatch the bank line first/)
  })
  it("is not offered without the journal posting permission", async () => {
    perms = new Set(["BOOKKEEPING_READ", "BOOKKEEPING_MANAGE"])
    withJournals([posted({})])
    show(<JournalsTab />)
    await screen.findByText("J-2")
    expect(screen.queryByText("Reverse")).toBeNull()
  })
})

describe("Editing a draft journal", () => {
  const lines = [{ id: "l1", accountId: "a1", description: null, debitAmount: 500, creditAmount: 0 }, { id: "l2", accountId: "a2", description: "Sale", debitAmount: 0, creditAmount: 500 }]
  const j = (o: any) => ({ id: "j7", entryNumber: "J-7", entryDate: "2026-10-01", description: "Rent", reference: "R1", entryType: "MANUAL", status: "DRAFT", totalDebit: 500, totalCredit: 500, lines, ...o })
  const withJournals = (list: any[]) => get.mockImplementation(((orig: any) => (url: string) => url.includes("/journal-entries") ? ok({ content: list }) : orig(url))(get.getMockImplementation()))

  it("loads the draft into the form and saves the changes in place", async () => {
    withJournals([j({})])
    put.mockResolvedValueOnce({ data: { data: {} } })
    show(<JournalsTab />)
    fireEvent.click(await screen.findByRole("button", { name: "Edit" }))
    await screen.findByText("Edit draft J-7")
    expect((screen.getByLabelText("Journal description") as HTMLInputElement).value).toBe("Rent")
    expect((screen.getByLabelText("Line 1 debit") as HTMLInputElement).value).toBe("500")
    expect((screen.getByLabelText("Line 2 credit") as HTMLInputElement).value).toBe("500")
    fireEvent.change(screen.getByLabelText("Journal description"), { target: { value: "  October rent  " } })
    fireEvent.change(screen.getByLabelText("Line 1 debit"), { target: { value: "450" } })
    fireEvent.change(screen.getByLabelText("Line 2 credit"), { target: { value: "450" } })
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/bookkeeping/journal-entries/j7", {
      entryDate: "2026-10-01", description: "October rent", reference: "R1",
      lines: [{ accountId: "a1", description: null, debitAmount: 450, creditAmount: 0 }, { accountId: "a2", description: "Sale", debitAmount: 0, creditAmount: 450 }],
    }))
    expect(post).not.toHaveBeenCalled()
    await screen.findByText(/Draft J-7 updated/)
    expect(screen.queryByText("Edit draft J-7")).toBeNull()
  })
  it("does not save an unbalanced draft and Cancel edit sends nothing", async () => {
    withJournals([j({})])
    show(<JournalsTab />)
    fireEvent.click(await screen.findByRole("button", { name: "Edit" }))
    fireEvent.change(screen.getByLabelText("Line 1 debit"), { target: { value: "450" } })
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }))
    expect((await screen.findAllByText(/differ by/)).length).toBeGreaterThan(0)
    expect(put).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole("button", { name: "Cancel edit" }))
    expect(screen.getByText("New journal")).toBeTruthy()
    expect(put).not.toHaveBeenCalled()
  })
  it("shows the server's refusal and keeps the form", async () => {
    withJournals([j({})])
    put.mockRejectedValueOnce({ response: { data: { message: "This draft is in a closed month. Reopen the month to change it." } } })
    show(<JournalsTab />)
    fireEvent.click(await screen.findByRole("button", { name: "Edit" }))
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }))
    await screen.findByText(/closed month/)
    expect(screen.getByText("Edit draft J-7")).toBeTruthy()
  })
  it("is not offered for a posted journal or to someone who cannot manage", async () => {
    withJournals([j({ status: "POSTED" })])
    show(<JournalsTab />)
    await screen.findByText("J-7")
    expect(screen.queryByRole("button", { name: "Edit" })).toBeNull()
    cleanup()
    perms = new Set(["BOOKKEEPING_READ"])
    withJournals([j({})])
    show(<JournalsTab />)
    await screen.findByText("J-7")
    expect(screen.queryByRole("button", { name: "Edit" })).toBeNull()
  })
})

describe("Deleting a draft journal", () => {
  const line = { id: "l9", accountId: "a1", description: null, debitAmount: 500, creditAmount: 0 }
  const j = (o: any) => ({ id: "j5", entryNumber: "J-5", entryDate: "2026-10-01", description: "Opening", reference: null, entryType: "MANUAL", status: "DRAFT", totalDebit: 500, totalCredit: 500, lines: [line], ...o })
  const withJournals = (list: any[]) => get.mockImplementation(((orig: any) => (url: string) => url.includes("/journal-entries") ? ok({ content: list }) : orig(url))(get.getMockImplementation()))

  it("deletes a draft after a second click, sending the reason if given", async () => {
    withJournals([j({})])
    post.mockResolvedValueOnce({ data: { data: null } })
    show(<JournalsTab />)
    fireEvent.click(await screen.findByText("Delete draft"))
    expect(post).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText("Why delete (optional)"), { target: { value: "Wrong date" } })
    fireEvent.click(screen.getByText("Delete draft journal"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/journal-entries/j5/discard", { reason: "Wrong date" }))
    await screen.findByText(/Draft J-5 deleted/)
  })
  it("sends no reason when none is given, and Cancel sends nothing", async () => {
    withJournals([j({})])
    post.mockResolvedValueOnce({ data: { data: null } })
    show(<JournalsTab />)
    fireEvent.click(await screen.findByText("Delete draft"))
    fireEvent.click(screen.getByText("Cancel"))
    expect(post).not.toHaveBeenCalled()
    fireEvent.click(screen.getByText("Delete draft"))
    fireEvent.click(screen.getByText("Delete draft journal"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/journal-entries/j5/discard", { reason: null }))
  })
  it("is not offered for a posted journal", async () => {
    withJournals([j({ status: "POSTED" })])
    show(<JournalsTab />)
    await screen.findByText("J-5")
    expect(screen.queryByText("Delete draft")).toBeNull()
  })
  it("is not offered to someone who cannot manage", async () => {
    perms = new Set(["BOOKKEEPING_READ"])
    withJournals([j({})])
    show(<JournalsTab />)
    await screen.findByText("J-5")
    expect(screen.queryByText("Delete draft")).toBeNull()
  })
  it("shows the server's reason when it refuses", async () => {
    withJournals([j({})])
    post.mockRejectedValueOnce({ response: { data: { message: "A bank line is matched to this draft. Unmatch the bank line first." } } })
    show(<JournalsTab />)
    fireEvent.click(await screen.findByText("Delete draft"))
    fireEvent.click(screen.getByText("Delete draft journal"))
    await screen.findByText(/Unmatch the bank line first/)
  })
})

describe("Voiding an invoice", () => {
  const withInvoices = (list: any[]) => get.mockImplementation(((orig: any) => (url: string) => url.includes("/invoices") ? ok({ content: list }) : orig(url))(get.getMockImplementation()))
  const draft = invoices[0], part = invoices[1]

  it("voids an unpaid invoice with a reason and says time was given back", async () => {
    post.mockResolvedValueOnce({ data: { data: { timeEntriesReleased: 3, ledgerReversed: true, advice: "" } } })
    show(<InvoicesTab />)
    await screen.findByText("BKI-1")
    fireEvent.click(screen.getByRole("button", { name: "Void" }))
    const go = screen.getByText("Void invoice") as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Why void"), { target: { value: "Raised for the wrong client" } })
    fireEvent.click(go)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/invoices/i0/void", { reason: "Raised for the wrong client" }))
    await screen.findByText(/BKI-1 voided\. 3 time entries were given back/)
  })
  it("passes on the advice when Accounting could not be updated", async () => {
    post.mockResolvedValueOnce({ data: { data: { timeEntriesReleased: 0, ledgerReversed: false, advice: "The reversing entry could not be posted to Accounting just now." } } })
    show(<InvoicesTab />)
    await screen.findByText("BKI-1")
    fireEvent.click(screen.getByRole("button", { name: "Void" }))
    fireEvent.change(screen.getByLabelText("Why void"), { target: { value: "Raised for the wrong client" } })
    fireEvent.click(screen.getByText("Void invoice"))
    await screen.findByText(/could not be posted to Accounting/)
  })
  it("is not offered for a part-paid or an already void invoice, and a void one is not owing", async () => {
    withInvoices([part, { ...draft, id: "i9", invoiceNumber: "BKI-9", status: "VOID", total: 700, balance: 700 }])
    show(<InvoicesTab />)
    await screen.findByText("BKI-9")
    expect(screen.queryByRole("button", { name: "Void" })).toBeNull()
    expect(screen.getByText(/Owing on sent invoices/).textContent).toMatch(/1[\s\u00a0]?000/)
    expect(screen.getByText(/Owing on sent invoices/).textContent).not.toMatch(/1[\s\u00a0]?700/)
  })
  it("is not offered to someone without billing permission", async () => {
    perms = new Set(["BOOKKEEPING_READ", "BOOKKEEPING_MANAGE"])
    show(<InvoicesTab />)
    await screen.findByText("BKI-1")
    expect(screen.queryByRole("button", { name: "Void" })).toBeNull()
  })
  it("shows the server's reason when it refuses", async () => {
    post.mockRejectedValueOnce({ response: { data: { message: "Payments have been recorded against this invoice." } } })
    show(<InvoicesTab />)
    await screen.findByText("BKI-1")
    fireEvent.click(screen.getByRole("button", { name: "Void" }))
    fireEvent.change(screen.getByLabelText("Why void"), { target: { value: "Raised for the wrong client" } })
    fireEvent.click(screen.getByText("Void invoice"))
    await screen.findByText(/Payments have been recorded/)
  })
})
