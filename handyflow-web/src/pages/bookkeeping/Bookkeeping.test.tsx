// @vitest-environment jsdom
import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, useLocation } from "react-router-dom"

// Bookkeeping screens (finance F19 front end).
let perms = new Set<string>()
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p),
  usePermissions: (ps: string[], mode: 'any' | 'all' = 'any') => { const f = ((p: string) => perms.has(p)) as (p: string) => boolean; return mode === 'all' ? ps.every(f) : ps.some(f) } }))
const get = vi.fn(), post = vi.fn(), put = vi.fn(), del = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: any[]) => get(...a), post: (...a: any[]) => post(...a), put: (...a: any[]) => put(...a), delete: (...a: any[]) => del(...a) } }))
import WorkQueueTab from "./WorkQueueTab"
import ClientsTab from "./ClientsTab"
import BankLinesTab from "./BankLinesTab"
import BankRulesTab from "./BankRulesTab"
import QueriesTab from "./QueriesTab"
import HandoverTab from "./HandoverTab"
import PeriodsTab from "./PeriodsTab"
import JournalsTab from "./JournalsTab"
import ProfileTab from "./ProfileTab"
import ReconciliationPanel from "./ReconciliationPanel"
import ComplianceTab from "./ComplianceTab"
import DebtorsTab from "./DebtorsTab"
import ProfitabilityTab from "./ProfitabilityTab"
import OpeningBalancesTab from "./OpeningBalancesTab"
import YearEndTab from "./YearEndTab"
import ReportsTab from "./ReportsTab"

const ok = (data: any) => Promise.resolve({ data: { data } })
const clients = [{ id: "c1", clientCode: "BK-001", tradingName: "Acme Traders", status: "ACTIVE", vatNumber: "4123", contactName: "Jo", contactEmail: "jo@acme.test" },
  { id: "c2", clientCode: "BK-002", tradingName: "Old Co", status: "INACTIVE" }]
const banks = [{ id: "b1", clientId: "c1", accountId: "led1", bankName: "FNB", accountName: "Cheque", accountNumber: "6200", accountType: "CURRENT", currentBalance: 1000, active: true }]
const accounts = [{ id: "a1", accountCode: "6100", accountName: "Fuel", accountType: "EXPENSE" }, { id: "led1", accountCode: "1000", accountName: "Bank", accountType: "ASSET" }]
const txs = [
  { id: "t1", bankAccountId: "b1", transactionDate: "2026-10-01", description: "ENGEN SANDTON", reference: "R1", amount: 250, transactionType: "DEBIT", reconciled: false },
  { id: "t2", bankAccountId: "b1", transactionDate: "2026-10-02", description: "SALE INV 7", reference: null, amount: 900, transactionType: "CREDIT", reconciled: true },
]
const suggestions = [
  { transactionId: "t1", date: "2026-10-01", description: "ENGEN SANDTON", amount: 250, type: "DEBIT", ruleId: "r1", ruleName: "Fuel", contraAccountId: "a1" },
  { transactionId: "t3", date: "2026-10-03", description: "ENGEN WEST", amount: 80, type: "DEBIT", ruleId: "r1", ruleName: "Fuel", contraAccountId: "a1" },
]
const rule = { id: "r1", name: "Fuel", bankAccountId: null, direction: "OUT", text: "engen", field: "EITHER", min: null, max: null, priority: 10, active: true, contraAccountId: "a1" }
const query = { id: "q1", kind: "MISSING_DOCUMENT", transactionId: null, question: "Slip for R250", status: "OPEN", answer: null, documentRef: null, askedAt: "2026-10-01T08:00:00Z", answeredAt: null, daysOpen: 3 }
let work = [{ clientId: "c1", clientName: "Acme Traders", unreconciled: 4, oldestUnreconciled: "2026-08-01", openQueries: 1, missingDocuments: 1, draftJournals: 0 },
  { clientId: "c2", clientName: "Old Co", unreconciled: 0, oldestUnreconciled: null, openQueries: 0, missingDocuments: 0, draftJournals: 0 }]
let handovers: any[] = []

function Probe() { const l = useLocation(); return <div data-testid="loc">{l.pathname}{l.search}</div> }
const show = (ui: React.ReactElement, at = "/bookkeeping/x?client=c1") => render(
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <MemoryRouter initialEntries={[at]}>{ui}<Probe /></MemoryRouter></QueryClientProvider>)

beforeEach(() => {
  perms = new Set(["BOOKKEEPING_READ", "BOOKKEEPING_MANAGE", "BOOKKEEPING_ADMIN"])
  try { window.localStorage.clear() } catch { /* ignore */ }
  get.mockReset(); post.mockReset(); put.mockReset(); del.mockReset(); handovers = []
  work = [{ ...work[0] }, { ...work[1] }]
  get.mockImplementation((url: string) =>
    url.includes("/work-queue") ? ok(work)
    : url.includes("/suggestions") ? ok(suggestions)
    : url.includes("/match-candidates") ? ok([{ journalLineId: "jl1", entryNumber: "J-9", entryDate: "2026-10-01", description: "Fuel", amount: 250, exactMatch: true }])
    : url.includes("/bank-transactions") ? ok({ content: txs, last: true })
    : url.includes("/bank-accounts") ? ok({ content: banks })
    : url.includes("/bank-rules") ? ok([rule])
    : url.includes("/queries") ? ok([query])
    : url.includes("/handovers") ? ok(handovers)
    : url.includes("/periods") ? ok({ content: [{ id: "p1", periodYear: 2026, periodMonth: 9, status: "OPEN" }, { id: "p0", periodYear: 2026, periodMonth: 8, status: "CLOSED" }] })
    : url.includes("/accounts") ? ok(accounts)
    : url.includes("/clients") ? ok({ content: clients })
    : ok([]))
  post.mockResolvedValue({ data: { data: [] } }); put.mockResolvedValue({ data: { data: {} } })
})
afterEach(cleanup)

describe("WorkQueueTab", () => {
  it("lists clients with something outstanding and hides finished ones", async () => {
    show(<WorkQueueTab />)
    await screen.findByText("Acme Traders")
    expect(screen.queryByText("Old Co")).toBeNull()
    fireEvent.click(screen.getByLabelText("Show clients with nothing outstanding"))
    expect(await screen.findByText("Old Co")).toBeTruthy()
  })
  it("opens the client's bank lines from the count", async () => {
    show(<WorkQueueTab />)
    await screen.findByText("Acme Traders")
    fireEvent.click(screen.getByText("4"))
    expect(screen.getByTestId("loc").textContent).toBe("/bookkeeping/bank?client=c1")
  })
})

describe("ClientsTab", () => {
  it("adds a client with blank optional fields sent as null", async () => {
    show(<ClientsTab />)
    await screen.findByText("Acme Traders")
    const add = screen.getByText("Add client") as HTMLButtonElement
    fireEvent.click(add)
    expect(post).not.toHaveBeenCalled()
    expect((await screen.findByRole("alert")).textContent).toContain("trading name")
    fireEvent.change(screen.getByLabelText("Trading name"), { target: { value: "  New Co " } })
    fireEvent.click(add)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients", expect.objectContaining({ tradingName: "New Co", vatNumber: null, address: null })))
  })
  it("switches a client off", async () => {
    show(<ClientsTab />)
    await screen.findByText("Acme Traders")
    fireEvent.click(screen.getAllByText("Switch off")[0])
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/deactivate"))
  })
  it("read-only users see no editing controls", async () => {
    perms = new Set(["BOOKKEEPING_READ"])
    show(<ClientsTab />)
    await screen.findByText("Acme Traders")
    expect(screen.queryByText("Add client")).toBeNull()
    expect(screen.queryByText("Edit")).toBeNull()
  })
})

describe("BankLinesTab", () => {
  it("shows only lines not yet categorised by default", async () => {
    show(<BankLinesTab />)
    await screen.findByText("Book to account")
    expect(screen.queryByText("SALE INV 7")).toBeNull()
    fireEvent.click(screen.getByLabelText("Only lines not yet categorised"))
    expect(await screen.findByText("SALE INV 7")).toBeTruthy()
  })
  it("categorises the ticked rule suggestions only", async () => {
    post.mockResolvedValueOnce({ data: { data: { done: 1 } } })
    show(<BankLinesTab />)
    await screen.findByText(/Your rules recognise 2 lines/)
    fireEvent.click(screen.getByLabelText("Include ENGEN WEST"))
    fireEvent.click(screen.getByText("Categorise 1 line"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/bank-transactions/categorise", { items: [{ transactionId: "t1", contraAccountId: "a1" }] }))
    await screen.findByText("1 line categorised.")
  })
  it("never sends a line that no rule recognised", async () => {
    const plain = { transactionId: "t9", date: "2026-10-04", description: "UNKNOWN PAYEE", amount: 10, type: "DEBIT", ruleId: null, ruleName: null, contraAccountId: null }
    get.mockImplementation(((orig: any) => (url: string) => url.includes("/suggestions") ? ok([...suggestions, plain]) : orig(url))(get.getMockImplementation()))
    post.mockResolvedValueOnce({ data: { data: { done: 2 } } })
    show(<BankLinesTab />)
    await screen.findByText(/Your rules recognise 2 lines/)
    fireEvent.click(screen.getByText("Categorise 2 lines"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/bank-transactions/categorise",
      { items: [{ transactionId: "t1", contraAccountId: "a1" }, { transactionId: "t3", contraAccountId: "a1" }] }))
  })
  it("reloads the list when a batch fails so booked lines are not sent again", async () => {
    post.mockRejectedValueOnce({ response: { data: { message: "Line 1 of 2 could not be categorised, so none were: period locked" } } })
    show(<BankLinesTab />)
    await screen.findByText(/Your rules recognise 2 lines/)
    const before = get.mock.calls.filter(c => String(c[0]).includes("/suggestions")).length
    fireEvent.click(screen.getByText("Categorise 2 lines"))
    await screen.findByRole("alert")
    await waitFor(() => expect(get.mock.calls.filter(c => String(c[0]).includes("/suggestions")).length).toBeGreaterThan(before))
  })
  it("books one line to an account", async () => {
    show(<BankLinesTab />)
    await screen.findByText("Book to account")
    fireEvent.click(screen.getByText("Book to account"))
    fireEvent.change(screen.getByLabelText("Account to book to"), { target: { value: "a1" } })
    fireEvent.click(screen.getByText("Book it"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/bank-transactions/t1/reconcile-new", { contraAccountId: "a1", description: "ENGEN SANDTON" }))
  })
  it("matches a line to a journal line", async () => {
    show(<BankLinesTab />)
    await screen.findByText("Book to account")
    fireEvent.click(screen.getByText("Match"))
    await screen.findByText(/J-9/)
    fireEvent.click(screen.getAllByText("Match").pop()!)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/bank-transactions/t1/reconcile", { journalLineId: "jl1" }))
  })
  it("read-only users cannot categorise, book or import", async () => {
    perms = new Set(["BOOKKEEPING_READ"])
    show(<BankLinesTab />)
    await screen.findByText("ENGEN SANDTON")
    expect(screen.queryByText("Book to account")).toBeNull()
    expect(screen.queryByText(/Your rules recognise/)).toBeNull()
    expect(screen.queryByLabelText("Import CSV")).toBeNull()
  })
  it("asks for a client first", async () => {
    show(<BankLinesTab />, "/bookkeeping/bank")
    expect(await screen.findByText("Choose a client to work on.")).toBeTruthy()
  })
})

describe("BankRulesTab", () => {
  it("explains why a rule cannot be added yet, then adds it", async () => {
    show(<BankRulesTab />)
    await screen.findByText("Fuel")
    const add = screen.getByText("Add rule") as HTMLButtonElement
    fireEvent.change(screen.getByLabelText("Rule name"), { target: { value: "Rent" } })
    fireEvent.change(screen.getByLabelText("Book to account"), { target: { value: "a1" } })
    expect(screen.getByText(/would match every line/)).toBeTruthy()
    fireEvent.click(add)
    expect(post).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText("Words to look for"), { target: { value: "landlord" } })
    expect(add.disabled).toBe(false)
    fireEvent.click(add)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/bank-rules",
      expect.objectContaining({ name: "Rent", text: "landlord", direction: "ANY", contraAccountId: "a1", bankAccountId: null, min: null })))
  })
  it("switches a rule off using the query-string the server expects", async () => {
    show(<BankRulesTab />)
    await screen.findByText("Fuel")
    fireEvent.click(screen.getByText("Switch off"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/bank-rules/r1/active?active=false"))
  })
})

describe("QueriesTab", () => {
  it("shows open queries and asks a new one", async () => {
    show(<QueriesTab />)
    await screen.findByText("Slip for R250")
    fireEvent.change(screen.getByLabelText("What do you need"), { target: { value: "hi" } })
    fireEvent.click(screen.getByText("Ask"))
    expect(post).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText("What do you need"), { target: { value: "Statement for August" } })
    fireEvent.click(screen.getByText("Ask"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/queries", { kind: "QUESTION", transactionId: null, question: "Statement for August" }))
  })
  describe("files the client sent", () => {
    const answered = { ...query, id: "q2", status: "ANSWERED", question: "August statement", answeredAt: "2026-10-05T08:00:00Z" }
    const file = { id: "f1", queryId: "q2", fileName: "august.pdf", contentType: "application/pdf", sizeBytes: 2048, uploadedAt: "2026-10-05T08:00:00Z" }
    const serveFiles = (files: any[]) => get.mockImplementation(((orig: any) => (url: string) =>
      url.endsWith("/queries") ? ok([query, answered]) : url.endsWith("/queries/q2/files") ? ok(files) : orig(url))(get.getMockImplementation()))

    it("lists them for an answered request and downloads one", async () => {
      serveFiles([file])
      ;(URL as any).createObjectURL = vi.fn(() => "blob:x"); (URL as any).revokeObjectURL = vi.fn()
      show(<QueriesTab />)
      await screen.findByText("Slip for R250")
      fireEvent.change(screen.getByLabelText("Show"), { target: { value: "ALL" } })
      await screen.findByText("August statement")
      expect(screen.getAllByRole("button", { name: "Files" }).length).toBe(1) // not offered while a request is still open
      fireEvent.click(screen.getByRole("button", { name: "Files" }))
      fireEvent.click(await screen.findByRole("button", { name: "Download august.pdf" }))
      await waitFor(() => expect(get.mock.calls.some(c => String(c[0]).endsWith("/clients/c1/request-files/f1") && c[1]?.responseType === "blob")).toBe(true))
    })
    it("says when the client sent nothing", async () => {
      serveFiles([])
      show(<QueriesTab />)
      await screen.findByText("Slip for R250")
      fireEvent.change(screen.getByLabelText("Show"), { target: { value: "ALL" } })
      await screen.findByText("August statement")
      fireEvent.click(screen.getByRole("button", { name: "Files" }))
      await screen.findByText(/has not sent any files/)
    })
  })
  it("records an answer", async () => {
    show(<QueriesTab />)
    await screen.findByText("Slip for R250")
    fireEvent.click(screen.getByText("Record answer"))
    expect((screen.getByText("Save answer") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Where the document is"), { target: { value: "Dropbox/Oct" } })
    fireEvent.click(screen.getByText("Save answer"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/queries/q1/answer", { answer: null, documentRef: "Dropbox/Oct" }))
  })
})

describe("HandoverTab", () => {
  it("says what stands in the way and sends once clear", async () => {
    show(<HandoverTab />)
    await screen.findByText(/Before handing over: 4 not categorised/)
    fireEvent.change(screen.getByLabelText("Handover date"), { target: { value: "2026-09-30" } })
    expect(screen.getByText("4 bank lines are not categorised yet.")).toBeTruthy()
    fireEvent.click(screen.getByText("Send"))
    expect(post).not.toHaveBeenCalled()
    work[0].unreconciled = 0
    cleanup()
    show(<HandoverTab />)
    await screen.findByText(/Before handing over/)
    fireEvent.change(screen.getByLabelText("Handover date"), { target: { value: "2026-09-30" } })
    fireEvent.click(screen.getByText("Send"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/handovers", { periodEnd: "2026-09-30", note: null }))
  })
  it("a returned handover needs a reason", async () => {
    handovers = [{ id: "h1", periodEnd: "2026-09-30", status: "SENT", openQueries: 0, note: null, sentAt: "2026-10-02T08:00:00Z", respondedAt: null, responseNote: null, warnings: [] }]
    show(<HandoverTab />)
    await screen.findByText("With the accountant")
    fireEvent.click(screen.getByText("Return"))
    fireEvent.change(screen.getByLabelText("Reply note"), { target: { value: "short" } })
    expect((screen.getByText("Return handover") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reply note"), { target: { value: "July bank lines are missing" } })
    fireEvent.click(screen.getByText("Return handover"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/handovers/h1/return", { note: "July bank lines are missing" }))
  })
  it("only an administrator can accept or return", async () => {
    perms = new Set(["BOOKKEEPING_READ", "BOOKKEEPING_MANAGE"])
    handovers = [{ id: "h1", periodEnd: "2026-09-30", status: "SENT", openQueries: 0, note: null, sentAt: "2026-10-02T08:00:00Z", respondedAt: null, responseNote: null, warnings: [] }]
    show(<HandoverTab />)
    await screen.findByText("With the accountant")
    expect(screen.queryByText("Accept")).toBeNull()
  })
})

describe("PeriodsTab", () => {
  const withCheck = (check: object) =>
    get.mockImplementation(((orig: any) => (url: string) => url.includes("/close-check") ? ok(check) : orig(url))(get.getMockImplementation()))

  it("closes a clean month straight away and offers reopen only on a closed one", async () => {
    withCheck({ unreconciledBankLines: 0, draftJournals: 0, message: "" })
    show(<PeriodsTab />)
    await screen.findByText(/September 2026/)
    fireEvent.click(screen.getByText("Close month"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/periods/p1/close", { acknowledge: false }))
    expect(screen.getAllByText("Reopen")).toHaveLength(1)
  })
  it("a month with open items needs a reason to close", async () => {
    withCheck({ unreconciledBankLines: 2, draftJournals: 0, message: "2 bank lines are not reconciled" })
    show(<PeriodsTab />)
    await screen.findByText(/September 2026/)
    fireEvent.click(screen.getByText("Close month"))
    await screen.findByText(/2 bank lines are not reconciled/)
    expect((screen.getByText("Close anyway") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Why close with items open"), { target: { value: "Client lost the slips" } })
    fireEvent.click(screen.getByText("Close anyway"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/periods/p1/close", { acknowledge: true, note: "Client lost the slips" }))
  })
  it("reopening needs a reason", async () => {
    show(<PeriodsTab />)
    await screen.findByText(/September 2026/)
    fireEvent.click(screen.getByText("Reopen"))
    expect((screen.getByText("Reopen month") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Why reopen"), { target: { value: "Late supplier invoice found" } })
    fireEvent.click(screen.getByText("Reopen month"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/periods/p0/reopen", { reason: "Late supplier invoice found" }))
  })
})

describe("ClientTeamPanel on the clients tab", () => {
  const team = [{ id: "a1", userId: "u1", userName: "Thandi Mokoena", role: "BOOKKEEPER" }]
  const withTeam = () => get.mockImplementation(((orig: any) => (url: string) =>
    url.includes("/assignments") ? ok(team)
    : url.includes("/identity/users") ? ok({ content: [{ id: "u1", firstName: "Thandi", lastName: "Mokoena" }, { id: "u2", firstName: "Sipho", lastName: "Dlamini" }] })
    : orig(url))(get.getMockImplementation()))

  it("shows who is on the client and assigns someone", async () => {
    perms = new Set(["BOOKKEEPING_READ", "BOOKKEEPING_MANAGE", "BOOKKEEPING_ADMIN", "BOOKKEEPING_ASSIGN"])
    withTeam()
    show(<ClientsTab />)
    await screen.findByText("Acme Traders")
    fireEvent.click(screen.getAllByText("Team")[0])
    await screen.findByText(/Thandi Mokoena — Bookkeeper/)
    fireEvent.change(screen.getByLabelText("Person"), { target: { value: "u2" } })
    fireEvent.click(screen.getByText("Assign"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/assignments", { userId: "u2", role: "BOOKKEEPER" }))
  })
  it("without the assign permission the team is read only", async () => {
    withTeam()
    show(<ClientsTab />)
    await screen.findByText("Acme Traders")
    fireEvent.click(screen.getAllByText("Team")[0])
    await screen.findByText(/Thandi Mokoena — Bookkeeper/)
    expect(screen.queryByText("Assign")).toBeNull()
    expect(screen.queryByText("Remove")).toBeNull()
  })
})

describe("posting a journal you prepared", () => {
  const draft = { id: "j1", entryNumber: "JE-00001", entryDate: "2026-10-01", description: "Accrual", reference: null, entryType: "MANUAL", status: "DRAFT", totalDebit: 100, totalCredit: 100, lines: [] }
  const withJournals = () => get.mockImplementation(((orig: any) => (url: string) => url.includes("/journal-entries") ? ok({ content: [draft] }) : orig(url))(get.getMockImplementation()))

  it("asks for a reason when the server says the preparer must give one, then posts with it", async () => {
    withJournals()
    post.mockRejectedValueOnce({ response: { data: { errorCode: "SELF_POST_NEEDS_REASON", message: "x" } } })
    show(<JournalsTab />)
    await screen.findByText("JE-00001")
    fireEvent.click(screen.getByText("Post"))
    await screen.findByText(/You prepared this journal/)
    expect((screen.getByText("Post journal") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Why you are posting your own journal"), { target: { value: "Only person in the practice" } })
    fireEvent.click(screen.getByText("Post journal"))
    await waitFor(() => expect(post).toHaveBeenLastCalledWith("/api/v1/bookkeeping/journal-entries/j1/post", { reason: "Only person in the practice" }))
  })
  it("posts straight away when no reason is needed", async () => {
    withJournals()
    show(<JournalsTab />)
    await screen.findByText("JE-00001")
    fireEvent.click(screen.getByText("Post"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/journal-entries/j1/post"))
    expect(screen.queryByText(/You prepared this journal/)).toBeNull()
  })
})

describe("separate posting setting", () => {
  it("an administrator can turn it on", async () => {
    get.mockImplementation(((orig: any) => (url: string) => url.includes("/settings") ? ok({ journalSeparation: "OFF" }) : url.includes("/profile") ? ok({ id: "p", practiceName: "Prac" }) : orig(url))(get.getMockImplementation()))
    show(<ProfileTab />)
    const btnOn = await screen.findByText("Turn on separate posting")
    await waitFor(() => expect((btnOn as HTMLButtonElement).disabled).toBe(false))
    fireEvent.click(btnOn)
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/bookkeeping/settings", { journalSeparation: "ON" }))
  })
  it("others do not get the button", async () => {
    perms = new Set(["BOOKKEEPING_READ", "BOOKKEEPING_MANAGE"])
    get.mockImplementation(((orig: any) => (url: string) => url.includes("/settings") ? ok({ journalSeparation: "OFF" }) : url.includes("/profile") ? ok({ id: "p", practiceName: "Prac" }) : orig(url))(get.getMockImplementation()))
    show(<ProfileTab />)
    await screen.findByText("Journal posting")
    expect(screen.queryByText("Turn on separate posting")).toBeNull()
  })
})

describe("granular bookkeeping permissions", () => {
  it("manage alone does not show Post or Close month; the specific permissions do", async () => {
    const draft = { id: "j1", entryNumber: "JE-00002", entryDate: "2026-10-01", description: "x", reference: null, entryType: "MANUAL", status: "DRAFT", totalDebit: 1, totalCredit: 1, lines: [] }
    get.mockImplementation(((orig: any) => (url: string) => url.includes("/journal-entries") ? ok({ content: [draft] }) : orig(url))(get.getMockImplementation()))
    perms = new Set(["BOOKKEEPING_READ", "BOOKKEEPING_MANAGE"])
    const a = show(<JournalsTab />)
    await screen.findByText("JE-00002")
    expect(screen.queryByText("Post")).toBeNull()
    a.unmount()
    perms = new Set(["BOOKKEEPING_READ", "BOOKKEEPING_JOURNAL_POST"])
    show(<JournalsTab />)
    await screen.findByText("JE-00002")
    expect(screen.getByText("Post")).toBeTruthy()
  })
  it("closing and reopening are separate", async () => {
    perms = new Set(["BOOKKEEPING_READ", "BOOKKEEPING_PERIOD_CLOSE"])
    show(<PeriodsTab />)
    await screen.findByText(/September 2026/)
    expect(screen.getByText("Close month")).toBeTruthy()
    expect(screen.queryByText("Reopen")).toBeNull()
  })
})

describe("ReconciliationPanel", () => {
  const figs = (o: any) => ({ year: 2026, month: 10, statementOpening: 1000, statementClosing: 1650, linesIn: 900, linesOut: 250, statementDifference: 0, bookBalance: 1650, bookDifference: 0, unreconciled: 0, suggestedOpening: 1000, ...o })
  const serve = (f: any) => get.mockImplementation((url: string) => url.includes("/figures") ? ok(f) : ok([]))

  it("signs off a clean month without a reason", async () => {
    serve(figs({}))
    show(<ReconciliationPanel clientId="c1" bankAccountId="b1" />)
    fireEvent.click(screen.getByText("Month-end reconciliation"))
    fireEvent.change(screen.getByLabelText("Statement opening balance"), { target: { value: "1000" } })
    fireEvent.change(screen.getByLabelText("Statement closing balance"), { target: { value: "1650" } })
    await screen.findByText("Everything agrees.")
    fireEvent.click(screen.getByText("Sign off"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/bank-accounts/b1/reconciliations", expect.objectContaining({ statementOpening: 1000, statementClosing: 1650, note: null })))
  })
  describe("review by a second person", () => {
    const rec = (o: any) => ({ id: "r1", bankAccountId: "b1", year: 2026, month: 10, statementOpening: 1000, statementClosing: 1650, statementDifference: 0, bookBalance: 1650, bookDifference: 0,
      unreconciled: 0, note: null, signedBy: "u1", signedAt: "2026-11-02T08:00:00Z", current: true, reviewedBy: null, reviewedAt: null, reviewNote: null, ...o })
    const serveHistory = (list: any[]) => get.mockImplementation((url: string) => url.includes("/figures") ? ok(figs({})) : url.endsWith("/reconciliations") ? ok(list) : ok([]))
    const openPanel = async () => { show(<ReconciliationPanel clientId="c1" bankAccountId="b1" />); fireEvent.click(screen.getByText("Month-end reconciliation")) }

    it("offers a review on a current signed reconciliation and sends the reason", async () => {
      serveHistory([rec({})])
      await openPanel()
      await screen.findByText("Awaiting review")
      fireEvent.click(screen.getByRole("button", { name: "Review" }))
      fireEvent.change(screen.getByLabelText("Why you are reviewing it"), { target: { value: "  Sole bookkeeper  " } })
      fireEvent.click(screen.getByText("Confirm review"))
      await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/bank-accounts/b1/reconciliations/r1/review", { note: "Sole bookkeeper" }))
      await screen.findByText("Reconciliation reviewed.")
    })
    it("sends no reason when none is typed", async () => {
      serveHistory([rec({})])
      await openPanel()
      await screen.findByText("Awaiting review")
      fireEvent.click(screen.getByRole("button", { name: "Review" }))
      fireEvent.click(screen.getByText("Confirm review"))
      await waitFor(() => expect(post).toHaveBeenCalledWith(expect.stringContaining("/r1/review"), { note: null }))
    })
    it("shows the server's refusal", async () => {
      serveHistory([rec({})])
      post.mockRejectedValueOnce({ response: { data: { message: "You signed this reconciliation. To review it yourself, say why." } } })
      await openPanel()
      await screen.findByText("Awaiting review")
      fireEvent.click(screen.getByRole("button", { name: "Review" }))
      fireEvent.click(screen.getByText("Confirm review"))
      await screen.findByText(/You signed this reconciliation/)
    })
    it("shows a reviewed one as reviewed and a replaced one without a button", async () => {
      serveHistory([rec({ reviewedAt: "2026-11-03T08:00:00Z", reviewedBy: "u2", reviewNote: "Checked against the statement" }), rec({ id: "r0", current: false })])
      await openPanel()
      await screen.findByText(/Reviewed/)
      expect(screen.getByText("Checked against the statement")).toBeTruthy()
      expect(screen.queryByRole("button", { name: "Review" })).toBeNull()
    })
  })
  it("open lines hold the button until a reason is given", async () => {
    serve(figs({ unreconciled: 3 }))
    show(<ReconciliationPanel clientId="c1" bankAccountId="b1" />)
    fireEvent.click(screen.getByText("Month-end reconciliation"))
    fireEvent.change(screen.getByLabelText("Statement opening balance"), { target: { value: "1000" } })
    fireEvent.change(screen.getByLabelText("Statement closing balance"), { target: { value: "1650" } })
    await screen.findByText("Lines not yet reconciled")
    expect((screen.getByText("Sign off") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason for signing off with differences"), { target: { value: "Three slips outstanding" } })
    expect((screen.getByText("Sign off") as HTMLButtonElement).disabled).toBe(false)
  })
})

describe("deadlines", () => {
  it("the work queue says how overdue a client's books are", async () => {
    work = [{ ...work[0], oldestOpenMonth: "2026-10-01", booksDue: "2026-11-10", overdueDays: 29 } as any, { ...work[1] }]
    show(<WorkQueueTab />)
    await screen.findByText(/29 days overdue/)
  })
  it("an administrator saves the due day", async () => {
    get.mockImplementation(((orig: any) => (url: string) => url.includes("/settings") ? ok({ journalSeparation: "OFF", closeDueDay: 10 }) : url.includes("/profile") ? ok({ id: "p", practiceName: "Prac" }) : orig(url))(get.getMockImplementation()))
    show(<ProfileTab />)
    const input = await screen.findByLabelText("Books due on day")
    await waitFor(() => expect((input as HTMLInputElement).value).toBe("10"))
    fireEvent.change(input, { target: { value: "5" } })
    fireEvent.click(screen.getByText("Save due day"))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/bookkeeping/settings", { closeDueDay: 5 }))
  })
})

describe("client reminders setting", () => {
  const serveSettings = (o: any) => get.mockImplementation(((orig: any) => (url: string) => url.includes("/settings") ? ok({ journalSeparation: "OFF", closeDueDay: 10, clientReminders: "OFF", reminderAfterDays: 7, ...o }) : url.includes("/profile") ? ok({ id: "p", practiceName: "Prac" }) : orig(url))(get.getMockImplementation()))

  it("is off by default and an administrator turns it on", async () => {
    serveSettings({})
    show(<ProfileTab />)
    await screen.findByText(/Off: clients are not emailed/)
    await waitFor(() => expect((screen.getByText("Turn on client reminders") as HTMLButtonElement).disabled).toBe(false))
    fireEvent.click(screen.getByText("Turn on client reminders"))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/bookkeeping/settings", { clientReminders: "ON" }))
  })
  it("says what it does once on, and turns off again", async () => {
    serveSettings({ clientReminders: "ON", reminderAfterDays: 5 })
    show(<ProfileTab />)
    await screen.findByText(/On: a client's portal users are emailed when a request has been open 5 days/)
    fireEvent.click(screen.getByText("Turn off client reminders"))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/bookkeeping/settings", { clientReminders: "OFF" }))
  })
  it("saves the days only when they are a whole number from 2 to 60", async () => {
    serveSettings({})
    show(<ProfileTab />)
    const input = await screen.findByLabelText("Remind after days")
    await waitFor(() => expect((input as HTMLInputElement).value).toBe("7"))
    fireEvent.change(input, { target: { value: "1" } })
    expect((screen.getByText("Save days") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(input, { target: { value: "14" } })
    fireEvent.click(screen.getByText("Save days"))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/bookkeeping/settings", { reminderAfterDays: 14 }))
  })
  it("an administrator turns reconciliation review on and off", async () => {
    serveSettings({})
    show(<ProfileTab />)
    await screen.findByText(/Off: anyone who can manage the books can review a signed reconciliation/)
    await waitFor(() => expect((screen.getByText("Turn on reconciliation review") as HTMLButtonElement).disabled).toBe(false))
    fireEvent.click(screen.getByText("Turn on reconciliation review"))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/bookkeeping/settings", { reconciliationReview: "ON" }))
  })
  it("is not offered to someone who is not an administrator", async () => {
    perms = new Set(["BOOKKEEPING_READ", "BOOKKEEPING_MANAGE"])
    serveSettings({})
    show(<ProfileTab />)
    await screen.findByText(/Off: clients are not emailed/)
    expect(screen.queryByText("Turn on client reminders")).toBeNull()
  })
})

describe("ComplianceTab", () => {
  const entries = [
    { itemId: "i1", clientId: "c1", clientName: "Acme Traders", name: "Monthly return", frequency: "MONTHLY", dueDate: "2026-12-01", state: "OVERDUE", doneAt: null },
    { itemId: "i2", clientId: "c1", clientName: "Acme Traders", name: "Annual filing", frequency: "ANNUAL", dueDate: "2026-12-30", state: "UPCOMING", doneAt: null },
  ]
  const serve = () => get.mockImplementation((url: string) => url.includes("/compliance/calendar") ? ok(entries) : url.includes("/clients") ? ok({ content: clients }) : ok([]))

  it("lists overdue first and marks one done for its due date", async () => {
    serve()
    show(<ComplianceTab />)
    await screen.findByText("Monthly return")
    expect(screen.getByText("1 overdue")).toBeTruthy()
    fireEvent.click(screen.getAllByText("Mark done")[0])
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/compliance/i1/done", { dueDate: "2026-12-01" }))
  })
  it("adds a monthly deadline once it is complete", async () => {
    serve()
    show(<ComplianceTab />)
    await screen.findByText("Monthly return")
    fireEvent.click(screen.getByText("Add a deadline"))
    expect((screen.getByText("Save deadline") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Deadline client"), { target: { value: "c1" } })
    fireEvent.change(screen.getByLabelText("Deadline name"), { target: { value: "Payroll return" } })
    fireEvent.change(screen.getByLabelText("Due day of the month"), { target: { value: "7" } })
    fireEvent.click(screen.getByText("Save deadline"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/compliance", { name: "Payroll return", frequency: "MONTHLY", dueDay: 7, anchorMonth: null, dueDate: null }))
  })
  it("a reader can see but not change", async () => {
    serve(); perms = new Set(["BOOKKEEPING_READ"])
    show(<ComplianceTab />)
    await screen.findByText("Monthly return")
    expect(screen.queryByText("Mark done")).toBeNull()
    expect(screen.queryByText("Add a deadline")).toBeNull()
  })
})

describe("DebtorsTab", () => {
  const r = (o: any) => ({ clientId: "c1", clientName: "Acme Traders", current: 0, d1to30: 0, d31to60: 0, d61to90: 0, d90plus: 0, total: 0, oldestDaysLate: 0, invoices: 1, ...o })
  it("shows what is owed by age with a total and who to chase", async () => {
    const rows = [r({ d61to90: 200, total: 200, oldestDaysLate: 70 }), r({ clientId: "c2", clientName: "Old Co", current: 50, total: 50 })]
    get.mockImplementation((url: string) => url.includes("/debtors") ? ok({ asAt: "2026-12-09", rows, totals: r({ clientId: null, clientName: "Total", current: 50, d61to90: 200, total: 250, oldestDaysLate: 70, invoices: 2 }) }) : ok([]))
    show(<DebtorsTab />)
    await screen.findByText("Acme Traders")
    expect(screen.getByText("1 client")).toBeTruthy()
    expect(screen.getByText("80%")).toBeTruthy()
  })
  it("says so when nobody owes anything", async () => {
    get.mockImplementation((url: string) => url.includes("/debtors") ? ok({ asAt: "2026-12-09", rows: [], totals: r({ clientId: null, clientName: "Total" }) }) : ok([]))
    show(<DebtorsTab />)
    await screen.findByText("Nobody owes the practice anything.")
  })
})

describe("ProfitabilityTab", () => {
  const p = (o: any) => ({ clientId: "c1", clientName: "Acme Traders", hours: 5, billableHours: 4, timeValue: 2000, billedValue: 1000, unbilledValue: 500, writtenOffValue: 500, invoiced: 200, realisationPct: 50, revenuePerHour: 40, ...o })
  it("shows the figures and flags a client whose time is not being billed", async () => {
    get.mockImplementation((url: string) => url.includes("/profitability") ? ok({ from: "2026-09-10", to: "2026-12-09", rows: [p({})], totals: p({ clientId: null, clientName: "Total" }) }) : ok([]))
    show(<ProfitabilityTab />)
    await screen.findByText(/Time not being billed/)
    expect(screen.getByText("Total")).toBeTruthy()
    expect(get.mock.calls.some(c => String(c[0]).includes("/profitability?from="))).toBe(true)
  })
  it("will not ask for a backwards range", async () => {
    get.mockImplementation(() => ok({}))
    show(<ProfitabilityTab />)
    fireEvent.change(screen.getByLabelText("To date"), { target: { value: "2020-01-01" } })
    await screen.findByText("The end date is before the start date.")
  })
})

describe("OpeningBalancesTab", () => {
  const good = { alreadyExists: false, result: { lines: [{ code: "1000", debit: 500, credit: 0 }, { code: "2000", debit: 0, credit: 500 }], totalDebit: 500, totalCredit: 500, difference: 0, zeroRowsSkipped: 1, problems: [] } }
  const type = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } })
  beforeEach(() => { get.mockImplementation((url: string) => url.includes("/clients?") ? ok({ content: clients }) : ok([])) })

  it("checks the trial balance, then saves it as a draft journal", async () => {
    post.mockImplementation((url: string) => url.endsWith("/preview") ? ok(good) : ok({ entryNumber: "J-77" }))
    show(<OpeningBalancesTab />)
    await screen.findByLabelText("Trial balance")
    type("Trial balance", "Code,Debit,Credit\n1000,500,\n2000,,500\n3000,0,0")
    type("As at date", "2026-03-01")
    fireEvent.click(screen.getByText("Check"))
    await screen.findByText(/Ready to save as a draft journal/)
    expect(post.mock.calls[0][0]).toBe("/api/v1/bookkeeping/clients/c1/opening-balances/preview")
    expect(post.mock.calls[0][1].rows.length).toBe(3)
    fireEvent.click(screen.getByText("Save as draft journal"))
    await screen.findByText(/Saved as draft journal J-77/)
  })
  it("will not save an unbalanced trial balance and shows the server's reason", async () => {
    post.mockImplementation(() => ok({ alreadyExists: false, result: { ...good.result, difference: 100, problems: ["The trial balance does not balance: debits 500, credits 400, difference 100."] } }))
    show(<OpeningBalancesTab />)
    await screen.findByLabelText("Trial balance")
    type("Trial balance", "1000,500,0\n2000,0,400")
    type("As at date", "2026-03-01")
    fireEvent.click(screen.getByText("Check"))
    await screen.findByText(/does not balance/)
    expect((screen.getByText("Save as draft journal") as HTMLButtonElement).disabled).toBe(true)
  })
  it("names a line it cannot read and does not ask the server", async () => {
    show(<OpeningBalancesTab />)
    await screen.findByLabelText("Trial balance")
    type("Trial balance", "1000,abc,0")
    fireEvent.click(screen.getByText("Check"))
    await screen.findByText(/Line 1/)
    expect(post).not.toHaveBeenCalled()
  })
  it("will not save without an as-at date even when the check is clean", async () => {
    post.mockImplementation(() => ok(good))
    show(<OpeningBalancesTab />)
    await screen.findByLabelText("Trial balance")
    type("Trial balance", "1000,500,0\n2000,0,500")
    fireEvent.click(screen.getByText("Check"))
    await screen.findByText("Total")
    expect((screen.getByText("Save as draft journal") as HTMLButtonElement).disabled).toBe(true)
  })
})

describe("Bank file with other columns", () => {
  const file = (text: string) => new File([text], "stmt.csv", { type: "text/csv" })
  it("maps debit and credit columns, shows a preview and imports the standard file", async () => {
    post.mockImplementation(() => ok({ imported: 2, skippedDuplicates: 0 }))
    show(<BankLinesTab />)
    const pick = await screen.findAllByText(/FNB/)
    fireEvent.click(pick[0])
    fireEvent.click(await screen.findByText("Import a file with other columns…"))
    fireEvent.change(screen.getByLabelText("Bank file"), { target: { files: [file("Date;Narrative;Debit;Credit\n01/03/2026;ENGEN;250,00;\n02/03/2026;SALE;;900,00")] } })
    await screen.findByText(/2 lines in stmt\.csv/)
    expect(screen.getByText("ENGEN")).toBeTruthy()
    fireEvent.click(screen.getByText("Import these lines"))
    await waitFor(() => expect(post).toHaveBeenCalled())
    const sent = post.mock.calls.find(c => String(c[0]).endsWith("/bank-transactions/import"))!
    expect(atob(sent[1].csvBase64)).toBe('Date,Description,Reference,Amount\n2026-03-01,"ENGEN","",-250.00\n2026-03-02,"SALE","",900.00')
  })
  it("will not import while a line cannot be read", async () => {
    show(<BankLinesTab />)
    fireEvent.click((await screen.findAllByText(/FNB/))[0])
    fireEvent.click(await screen.findByText("Import a file with other columns…"))
    fireEvent.change(screen.getByLabelText("Bank file"), { target: { files: [file("Date,Description,Amount\n01/03/2026,OK,5\n02/03/2026,BAD,abc")] } })
    await screen.findByText(/Line 3/)
    expect((screen.getByText("Import these lines") as HTMLButtonElement).disabled).toBe(true)
  })
})

describe("Correcting a bank line", () => {
  const withLine = (extra: any) => get.mockImplementation(((orig: any) => (url: string) =>
    url.includes("/bank-transactions?") ? ok({ content: [{ ...txs[1], ...extra }], last: true }) : orig(url))(get.getMockImplementation()))
  const showMatched = async () => { show(<BankLinesTab />); fireEvent.click(await screen.findByLabelText("Only lines not yet categorised")); await screen.findByText("SALE INV 7") }

  it("removes a match with a reason, and says when a signed reconciliation needs signing again", async () => {
    withLine({})
    post.mockResolvedValueOnce({ data: { data: { advice: "This month's bank reconciliation was signed off before this change and no longer matches the lines. Check it and sign it off again." } } })
    await showMatched()
    expect(screen.queryByText("Undo categorisation")).toBeNull() // this line was matched to an existing journal
    fireEvent.click(screen.getByText("Unmatch"))
    const go = screen.getByText("Remove the match") as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Why"), { target: { value: "Matched to the wrong payment" } })
    expect(go.disabled).toBe(false)
    fireEvent.click(go)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/bank-transactions/t2/unmatch", { reason: "Matched to the wrong payment" }))
    await screen.findByText(/sign it off again/)
  })
  it("offers undo only where the line made the journal, and reports the reversal", async () => {
    withLine({ bookedJournalId: "jx" })
    post.mockResolvedValueOnce({ data: { data: { reversalNumber: "J-12", advice: "" } } })
    await showMatched()
    fireEvent.click(screen.getByText("Undo categorisation"))
    fireEvent.change(screen.getByLabelText("Why"), { target: { value: "Booked to the wrong account" } })
    fireEvent.click(screen.getByText("Undo it"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/bank-transactions/t2/undo", { reason: "Booked to the wrong account" }))
    await screen.findByText(/reversed as J-12/)
  })
  it("shows the server's reason when it refuses", async () => {
    withLine({})
    post.mockRejectedValueOnce({ response: { data: { message: "The month of this line is closed. Reopen the month first if it must change." } } })
    await showMatched()
    fireEvent.click(screen.getByText("Unmatch"))
    fireEvent.change(screen.getByLabelText("Why"), { target: { value: "A good enough reason" } })
    fireEvent.click(screen.getByText("Remove the match"))
    await screen.findByText(/is closed/)
  })
  it("offers neither to someone who can only read", async () => {
    perms = new Set(["BOOKKEEPING_READ"])
    withLine({ bookedJournalId: "jx" })
    await showMatched()
    expect(screen.queryByText("Unmatch")).toBeNull()
    expect(screen.queryByText("Undo categorisation")).toBeNull()
  })
})

describe("YearEndTab", () => {
  const view = { yearEndMonth: 2, endYear: 2026, from: "2025-03-01", to: "2026-02-28", revenue: 1000, expenses: 300, netProfit: 700,
    warnings: ["2 draft journals are left out of these figures."], problem: null, canDraft: true, closingNumber: null, retainedEarningsCode: "3100" }
  const serve = (v: any) => get.mockImplementation((url: string) => url.includes("/clients?") ? ok({ content: clients }) : url.includes("/year-end") ? ok(v) : ok([]))

  it("shows the figures and warnings and drafts the closing journal", async () => {
    serve(view)
    post.mockImplementation(() => ok({ entryNumber: "J-90" }))
    show(<YearEndTab />)
    await screen.findByText("Net profit")
    expect(screen.getByText(/2 draft journals/)).toBeTruthy()
    fireEvent.click(screen.getByText("Draft closing journal"))
    await screen.findByText(/Closing journal J-90 drafted/)
    expect(post.mock.calls[0][0]).toBe("/api/v1/bookkeeping/clients/c1/year-end/closing-journal")
    expect(post.mock.calls[0][1]).toEqual({ endYear: 2026 })
  })
  it("does not offer to draft when the server says it cannot, and shows why", async () => {
    serve({ ...view, canDraft: false, problem: "This client has no account 3100 (retained earnings)." })
    show(<YearEndTab />)
    await screen.findByText(/no account 3100/)
    expect((screen.getByText("Draft closing journal") as HTMLButtonElement).disabled).toBe(true)
  })
  it("says a closing journal already exists", async () => {
    serve({ ...view, canDraft: false, closingNumber: "J-12", problem: "A closing journal already exists." })
    show(<YearEndTab />)
    await screen.findByText(/Closing journal J-12 already exists/)
  })
  it("asks for the year end month first, and saves it", async () => {
    serve({ ...view, yearEndMonth: null, endYear: null, from: null, to: null, canDraft: false, warnings: [], problem: "Set the financial year end month first." })
    put.mockImplementation(() => ok({ month: 6 }))
    show(<YearEndTab />)
    await screen.findByText(/Set the financial year end month first/)
    expect((screen.getByText("Save year end") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Year end month"), { target: { value: "6" } })
    fireEvent.click(screen.getByText("Save year end"))
    await waitFor(() => expect(put).toHaveBeenCalled())
    expect(put.mock.calls[0][1]).toEqual({ month: 6 })
  })
  it("hides the buttons from someone who can only read", async () => {
    perms = new Set(["BOOKKEEPING_READ"])
    serve(view)
    show(<YearEndTab />)
    await screen.findByText("Net profit")
    expect(screen.queryByText("Draft closing journal")).toBeNull()
    expect(screen.queryByText("Save year end")).toBeNull()
  })
})

describe("Plan panel in Profile", () => {
  const plan = { tier: "PRACTICE", tierName: "Practice", enforcement: "OFF", price: { monthlyExclVat: 1290, approved: false }, upgradeTo: "FIRM", warning: true, note: "Allowances are shown for information.",
    limits: [{ key: "CLIENT_FILES", label: "Client files", limit: 60, used: 63, status: "OVER", enforced: false, extraUnitPrice: 20, extraCharge: 60 }] }
  const serve = (p: any) => get.mockImplementation((url: string) => url.includes("/entitlements") ? ok(p) : url.includes("/settings") ? ok({ journalSeparation: "OFF" }) : url.includes("/profile") ? ok({ id: "p", practiceName: "Prac" }) : ok([]))
  it("shows allowances and extras, but not an unapproved price", async () => {
    serve(plan)
    show(<ProfileTab />)
    await screen.findByText(/Client files: 63 of 60/)
    expect(screen.getByText(/3 over/)).toBeTruthy()
    expect(screen.getByText(/would cover your current use/)).toBeTruthy()
    expect(screen.queryByText(/1.?290/)).toBeNull()
  })
  it("shows an approved price", async () => {
    serve({ ...plan, price: { monthlyExclVat: 1290, approved: true }, warning: false })
    show(<ProfileTab />)
    await screen.findByText(/a month excl. VAT/)
  })
})

describe("Deleting a bank line", () => {
  const withLine = (extra: any) => get.mockImplementation(((orig: any) => (url: string) =>
    url.includes("/bank-transactions?") ? ok({ content: [{ ...txs[0], description: "DUPLICATE LINE 9", ...extra }], last: true }) : orig(url))(get.getMockImplementation()))
  const showLine = async () => { show(<BankLinesTab />); await screen.findByText("DUPLICATE LINE 9") }

  it("deletes an unmatched line with a reason and says the balance was put back", async () => {
    withLine({})
    post.mockResolvedValueOnce({ data: { data: { advice: "" } } })
    await showLine()
    fireEvent.click(screen.getByText("Delete line"))
    const go = screen.getByText("Delete the line") as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Why"), { target: { value: "Imported twice by mistake" } })
    fireEvent.click(go)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/bank-transactions/t1/delete", { reason: "Imported twice by mistake" }))
    await screen.findByText(/balance after each later line/)
  })
  it("is not offered for a matched line", async () => {
    withLine({ reconciled: true })
    show(<BankLinesTab />)
    fireEvent.click(await screen.findByLabelText("Only lines not yet categorised"))
    await screen.findByText("DUPLICATE LINE 9")
    expect(screen.queryByText("Delete line")).toBeNull()
  })
  it("is not offered to someone who can only read", async () => {
    perms = new Set(["BOOKKEEPING_READ"])
    withLine({})
    await showLine()
    expect(screen.queryByText("Delete line")).toBeNull()
  })
  it("shows the server's reason when it refuses", async () => {
    withLine({})
    post.mockRejectedValueOnce({ response: { data: { message: "An open client query is about this line. Close the query first." } } })
    await showLine()
    fireEvent.click(screen.getByText("Delete line"))
    fireEvent.change(screen.getByLabelText("Why"), { target: { value: "Imported twice by mistake" } })
    fireEvent.click(screen.getByText("Delete the line"))
    await screen.findByText(/Close the query first/)
  })
})

describe("Splitting a bank line", () => {
  const withLine = () => get.mockImplementation(((orig: any) => (url: string) =>
    url.includes("/bank-transactions?") ? ok({ content: [{ ...txs[0], description: "SPLIT ME 7", amount: 115 }], last: true }) : orig(url))(get.getMockImplementation()))
  const open = async () => { show(<BankLinesTab />); await screen.findByText("SPLIT ME 7"); fireEvent.click(screen.getByText("Split")) }
  const fill = (i: number, account: string, amount: string) => {
    fireEvent.change(screen.getByLabelText(`Part ${i} account`), { target: { value: account } })
    fireEvent.change(screen.getByLabelText(`Part ${i} amount`), { target: { value: amount } })
  }

  it("will not book until the parts add up, and says how much is left", async () => {
    withLine()
    await open()
    const go = screen.getByText("Book the split") as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fill(1, "a1", "100")
    fill(2, "led1", "10")
    await screen.findByText("5.00 is still to allocate.")
    expect(go.disabled).toBe(true)
    fill(2, "led1", "15")
    await screen.findByText(/Adds up/)
    expect(go.disabled).toBe(false)
  })
  it("books the split with the parts and says it can be undone as a whole", async () => {
    withLine()
    post.mockResolvedValueOnce({ data: { data: {} } })
    await open()
    fill(1, "a1", "100")
    fill(2, "led1", "15")
    fireEvent.change(screen.getByLabelText("Part 1 note"), { target: { value: "Diesel" } })
    fireEvent.click(screen.getByText("Book the split"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/bookkeeping/clients/c1/bank-transactions/t1/reconcile-split",
      { parts: [{ accountId: "a1", amount: 100, note: "Diesel" }, { accountId: "led1", amount: 15, note: null }], description: "SPLIT ME 7" }))
    await screen.findByText(/Booked over 2 accounts/)
  })
  it("adds and removes parts, never below two", async () => {
    withLine()
    await open()
    expect(screen.queryByText("Remove part 1")).toBeNull()
    fireEvent.click(screen.getByText("Add a part"))
    expect(screen.getByLabelText("Part 3 amount")).toBeTruthy()
    fireEvent.click(screen.getByText("Remove part 3"))
    expect(screen.queryByLabelText("Part 3 amount")).toBeNull()
  })
  it("shows the server's reason when it refuses", async () => {
    withLine()
    post.mockRejectedValueOnce({ response: { data: { message: "Part 2 is on the bank account itself. Choose the account the money was for." } } })
    await open()
    fill(1, "a1", "100")
    fill(2, "led1", "15")
    fireEvent.click(screen.getByText("Book the split"))
    await screen.findByText(/bank account itself/)
  })
  it("is not offered to someone who can only read", async () => {
    perms = new Set(["BOOKKEEPING_READ"])
    withLine()
    show(<BankLinesTab />)
    await screen.findByText("SPLIT ME 7")
    expect(screen.queryByText("Split")).toBeNull()
  })
})

describe("Month history", () => {
  const events = [
    { id: "e2", event: "REOPENED", note: "Late supplier invoice found", unreconciled: 0, drafts: 0, doneBy: "u1", doneByName: "Thandi Mokoena", doneAt: "2026-04-02T09:00:00Z" },
    { id: "e1", event: "CLOSED", note: "Client lost the slips", unreconciled: 2, drafts: 1, doneBy: "u1", doneByName: "Thandi Mokoena", doneAt: "2026-03-31T10:00:00Z" },
  ]
  const serve = (list: any[]) => get.mockImplementation(((orig: any) => (url: string) => url.includes("/events") ? ok(list) : orig(url))(get.getMockImplementation()))

  it("shows who closed and reopened a month, with the reason and what was still open", async () => {
    serve(events)
    show(<PeriodsTab />)
    await screen.findByText(/September 2026/)
    fireEvent.click(screen.getAllByText("History")[1])
    await screen.findByText(/Reopened by Thandi Mokoena/)
    expect(screen.getByText(/Closed by Thandi Mokoena with 2 bank lines not categorised and 1 draft journal still open/)).toBeTruthy()
    expect(screen.getByText(/Client lost the slips/)).toBeTruthy()
    expect(get.mock.calls.some(c => String(c[0]).endsWith("/periods/p0/events"))).toBe(true)
  })
  it("says so when a month has no history, and Hide closes it", async () => {
    serve([])
    show(<PeriodsTab />)
    await screen.findByText(/September 2026/)
    fireEvent.click(screen.getAllByText("History")[0])
    await screen.findByText(/Nothing has been closed or reopened/)
    fireEvent.click(screen.getByText("Hide history"))
    expect(screen.queryByText(/Nothing has been closed or reopened/)).toBeNull()
  })
  describe("across all months", () => {
    const all = [
      { id: "x1", event: "CLOSED", note: "Two drafts left", unreconciled: 0, drafts: 2, doneBy: "u1", doneByName: "Thandi Mokoena", doneAt: "2026-11-05T08:00:00Z", periodYear: 2026, periodMonth: 10 },
      { id: "x2", event: "REOPENED", note: "Late invoice", unreconciled: 0, drafts: 0, doneBy: "u1", doneByName: null, doneAt: "2026-10-09T08:00:00Z", periodYear: 2026, periodMonth: 9 },
    ]
    const serveAll = (list: () => Promise<any>) => get.mockImplementation(((orig: any) => (url: string) => url.endsWith("/period-events") ? list() : orig(url))(get.getMockImplementation()))

    it("lists every close and reopen with its month, newest first", async () => {
      serveAll(() => ok(all))
      show(<PeriodsTab />)
      await screen.findByText(/September 2026/)
      fireEvent.click(screen.getByRole("button", { name: "All history" }))
      const items = await screen.findAllByRole("listitem")
      const text = items.map(i => i.textContent ?? "")
      expect(text[0]).toMatch(/October 2026: Closed by Thandi Mokoena with 2 draft journals still open/)
      expect(text[1]).toMatch(/September 2026: Reopened by Someone/)
      expect(screen.getByText(/Late invoice/)).toBeTruthy()
      expect(get.mock.calls.some(c => String(c[0]).endsWith("/clients/c1/period-events"))).toBe(true)
      fireEvent.click(screen.getByRole("button", { name: "Hide all history" }))
      expect(screen.queryByText(/Every close and reopen/)).toBeNull()
    })
    it("says so when there is nothing, and when it cannot be loaded", async () => {
      serveAll(() => ok([]))
      show(<PeriodsTab />)
      await screen.findByText(/September 2026/)
      fireEvent.click(screen.getByRole("button", { name: "All history" }))
      await screen.findByText(/No month has been closed or reopened for this client yet/)
      cleanup()
      serveAll(() => Promise.reject({ response: { status: 500 } }))
      show(<PeriodsTab />)
      await screen.findByText(/September 2026/)
      fireEvent.click(screen.getByRole("button", { name: "All history" }))
      await screen.findByText(/The history could not be loaded/)
    })
  })
  it("is visible to someone who can only read", async () => {
    perms = new Set(["BOOKKEEPING_READ"])
    serve(events)
    show(<PeriodsTab />)
    await screen.findByText(/September 2026/)
    expect(screen.getAllByText("History").length).toBe(2)
  })
})

describe("Only my clients", () => {
  const serve = (mine: string[]) => get.mockImplementation(((orig: any) => (url: string) => url.includes("/my-clients") ? ok(mine) : orig(url))(get.getMockImplementation()))

  it("narrows the client list to the ones I am assigned to", async () => {
    serve(["c1"])
    show(<ClientsTab />)
    await screen.findByText("Acme Traders")
    expect(screen.getByText("Old Co")).toBeTruthy()
    fireEvent.click(screen.getByLabelText("Only my clients"))
    await waitFor(() => expect(screen.queryByText("Old Co")).toBeNull())
    expect(screen.getByText("Acme Traders")).toBeTruthy()
    fireEvent.click(screen.getByLabelText("Only my clients"))
    await screen.findByText("Old Co")
  })
  it("remembers the tick next time, and the other screen follows it", async () => {
    serve(["c1"])
    const first = show(<ClientsTab />)
    await screen.findByText("Acme Traders")
    fireEvent.click(screen.getByLabelText("Only my clients"))
    await waitFor(() => expect(screen.queryByText("Old Co")).toBeNull())
    first.unmount()
    show(<ClientsTab />)
    await screen.findByText("Acme Traders")
    expect((screen.getByLabelText("Only my clients") as HTMLInputElement).checked).toBe(true)
    expect(screen.queryByText("Old Co")).toBeNull()
    cleanup()
    show(<WorkQueueTab />)
    expect((await screen.findByLabelText("Only my clients") as HTMLInputElement).checked).toBe(true)
  })
  it("forgets it when unticked, and works when storage is blocked", async () => {
    serve(["c1"])
    show(<ClientsTab />)
    await screen.findByText("Acme Traders")
    fireEvent.click(screen.getByLabelText("Only my clients"))
    fireEvent.click(screen.getByLabelText("Only my clients"))
    expect(window.localStorage.getItem("hf-bk-only-my-clients")).toBeNull()
    const spy = vi.spyOn(Storage.prototype, "setItem").mockImplementation(() => { throw new Error("blocked") })
    fireEvent.click(screen.getByLabelText("Only my clients"))
    await waitFor(() => expect(screen.queryByText("Old Co")).toBeNull())
    spy.mockRestore()
  })
  it("says so when I am not assigned to anyone", async () => {
    serve([])
    show(<ClientsTab />)
    await screen.findByText("Acme Traders")
    fireEvent.click(screen.getByLabelText("Only my clients"))
    await screen.findByText(/not assigned to any clients yet/)
  })
  it("narrows the work queue too", async () => {
    serve(["c2"])
    work = [{ ...work[0] }, { ...work[1], unreconciled: 3 }]
    show(<WorkQueueTab />)
    await screen.findByText("Acme Traders")
    fireEvent.click(screen.getByLabelText("Only my clients"))
    await waitFor(() => expect(screen.queryByText("Acme Traders")).toBeNull())
    expect(screen.getByText("Old Co")).toBeTruthy()
  })
  it("shows everything when the list cannot be fetched", async () => {
    get.mockImplementation(((orig: any) => (url: string) => url.includes("/my-clients") ? Promise.reject({ response: { status: 500 } }) : orig(url))(get.getMockImplementation()))
    show(<ClientsTab />)
    await screen.findByText("Acme Traders")
    fireEvent.click(screen.getByLabelText("Only my clients"))
    expect(screen.getByText("Old Co")).toBeTruthy()
  })
})

describe("ReportsTab", () => {
  const sec = (lines: any[], total: number) => ({ lines, total })
  const report = (o: any = {}) => ({ from: "2026-01-01", to: "2026-12-09", draftJournalsInRange: 0, report: {
    trial: { rows: [{ code: "1000", name: "Bank", debit: 5700, credit: 0 }, { code: "3000", name: "Capital", debit: 0, credit: 5000 }, { code: "4000", name: "Sales", debit: 0, credit: 700 }], totalDebit: 5700, totalCredit: 5700, balanced: true },
    pnl: { revenue: sec([{ code: "4000", name: "Sales", amount: 1000 }], 1000), expenses: sec([{ code: "6000", name: "Rent", amount: 300 }], 300), netProfit: 700 },
    sheet: { assets: sec([{ code: "1000", name: "Bank", amount: 5700 }], 5700), liabilities: sec([], 0), equity: sec([{ code: "3000", name: "Capital", amount: 5000 }], 5000), unclosedProfit: 700, totalEquityAndLiabilities: 5700, balanced: true },
    ...o } })
  const serve = (r: any) => get.mockImplementation(((orig: any) => (url: string) => url.includes("/reports") ? ok(r) : orig(url))(get.getMockImplementation()))

  it("shows profit and loss, balance sheet and trial balance for the chosen dates", async () => {
    serve(report())
    show(<ReportsTab />)
    await screen.findByText("Net profit")
    expect(screen.getByText("Total assets")).toBeTruthy()
    expect(screen.getByText("Total equity and liabilities")).toBeTruthy()
    expect(screen.getByText(/Profit not yet closed to retained earnings/)).toBeTruthy()
    expect(get.mock.calls.some(c => String(c[0]).endsWith("/clients/c1/reports") && c[1]?.params?.from && c[1]?.params?.to)).toBe(true)
  })
  it("asks for new figures when the dates change", async () => {
    serve(report())
    show(<ReportsTab />)
    await screen.findByText("Net profit")
    fireEvent.change(screen.getByLabelText("Report from"), { target: { value: "2026-03-01" } })
    await waitFor(() => expect(get.mock.calls.some(c => c[1]?.params?.from === "2026-03-01")).toBe(true))
  })
  it("says how many draft journals are left out", async () => {
    serve(report({}) && { ...report(), draftJournalsInRange: 2 })
    show(<ReportsTab />)
    await screen.findByText(/2 draft journals are not in these figures/)
  })
  it("warns when a statement does not balance", async () => {
    const r = report()
    r.report.sheet.balanced = false
    r.report.trial.balanced = false
    serve(r)
    show(<ReportsTab />)
    await screen.findByText(/balance sheet does not balance/)
    expect(screen.getByText(/trial balance does not balance/)).toBeTruthy()
  })
  it("shows a loss as a loss", async () => {
    const r = report()
    r.report.pnl.netProfit = -250
    serve(r)
    show(<ReportsTab />)
    await screen.findByText("Net loss")
  })
  it("does not ask the server for an impossible range, and shows a server error", async () => {
    serve(report())
    show(<ReportsTab />)
    await screen.findByText("Net profit")
    get.mockClear()
    fireEvent.change(screen.getByLabelText("Report to"), { target: { value: "2025-01-01" } })
    await screen.findByText(/cannot end before it starts/)
    expect(get.mock.calls.some(c => String(c[0]).includes("/reports") && c[1]?.params?.to === "2025-01-01")).toBe(false)
  })
  it("downloads the statements as a PDF for the chosen dates", async () => {
    serve(report())
    const open = vi.spyOn(window, "open").mockImplementation(() => null)
    ;(URL as any).createObjectURL = vi.fn(() => "blob:x"); (URL as any).revokeObjectURL = vi.fn()
    show(<ReportsTab />)
    await screen.findByText("Net profit")
    fireEvent.click(screen.getByRole("button", { name: "Download PDF" }))
    await waitFor(() => expect(open).toHaveBeenCalled())
    const call = get.mock.calls.find(c => String(c[0]).endsWith("/clients/c1/reports/pdf"))
    expect(call?.[1]?.responseType).toBe("blob")
    expect(call?.[1]?.params?.from).toBeTruthy()
    open.mockRestore()
  })
  it("cannot download until there are figures, and shows a PDF error", async () => {
    serve(report())
    show(<ReportsTab />)
    await screen.findByText("Net profit")
    get.mockImplementation(((orig: any) => (url: string) => url.endsWith("/reports/pdf") ? Promise.reject({ response: { data: { message: "No access to this client." } } }) : orig(url))(get.getMockImplementation()))
    fireEvent.click(screen.getByRole("button", { name: "Download PDF" }))
    await screen.findByText(/No access to this client/)
    fireEvent.change(screen.getByLabelText("Report to"), { target: { value: "2025-01-01" } })
    await screen.findByText(/cannot end before it starts/)
    expect((screen.getByRole("button", { name: "Download PDF" }) as HTMLButtonElement).disabled).toBe(true)
  })
  it("shows the server's message when it refuses", async () => {
    get.mockImplementation(((orig: any) => (url: string) => url.includes("/reports") ? Promise.reject({ response: { data: { message: "No access to this client." } } }) : orig(url))(get.getMockImplementation()))
    show(<ReportsTab />)
    await screen.findByText(/No access to this client/)
  })
})

describe("journals already saved with a negative amount", () => {
  const withCheck = (c: any) => get.mockImplementation(((orig: any) => (url: string) => url.includes("/journal-checks") ? ok(c) : orig(url))(get.getMockImplementation()))
  it("warns, naming the journals", async () => {
    withCheck({ journalsWithNegativeLines: 2, entryNumbers: ["JE-00003", "JE-00007"] })
    show(<JournalsTab />)
    expect(await screen.findByText(/2 journals have a negative amount on a line \(JE-00003, JE-00007\)/)).toBeTruthy()
  })
  it("says nothing when there are none", async () => {
    withCheck({ journalsWithNegativeLines: 0, entryNumbers: [] })
    show(<JournalsTab />)
    await screen.findByText("New journal")
    expect(screen.queryByText(/negative amount on a line/)).toBeNull()
  })
})
