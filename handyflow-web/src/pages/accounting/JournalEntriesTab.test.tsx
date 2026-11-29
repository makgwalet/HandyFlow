// @vitest-environment jsdom
import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

// Finance patch F2: whoever made a journal cannot post it; a reversal is a draft someone else posts.
let perms = new Set<string>()
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
vi.mock("../../hooks/useAuth", () => ({ useAuth: () => ({ user: { userId: "me" } }) }))
const get = vi.fn(), post = vi.fn(), del = vi.fn(), put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: {
  get: (...a: any[]) => get(...a), post: (...a: any[]) => post(...a), delete: (...a: any[]) => del(...a), put: (...a: any[]) => put(...a) } }))
import JournalEntriesTab from "./JournalEntriesTab"

const j = (id: string, entryNumber: string, status: string, createdBy: string | null) => ({
  id, entryNumber, entryDate: "2026-10-01", description: "Desc " + entryNumber, reference: "", entryType: "MANUAL",
  status, totalDebit: 100, totalCredit: 100, balanced: true, lines: [], createdBy, createdAt: "2026-10-01T00:00:00Z" })
const journals = [j("1", "JE-1", "DRAFT", "me"), j("2", "JE-2", "DRAFT", "someone"), j("3", "JE-3", "POSTED", null)]

const show = () => render(
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <JournalEntriesTab /></QueryClientProvider>)

beforeEach(() => {
  perms = new Set(["ACCOUNTING_READ", "ACCOUNTING_MANAGE", "ACCOUNTING_ADMIN"])
  get.mockReset(); post.mockReset(); del.mockReset(); put.mockReset()
  get.mockImplementation((url: string) => Promise.resolve({ data: { data:
    url.includes("journal-entries") ? { content: journals, totalElements: 3 } : [] } }))
  post.mockResolvedValue({ data: {} }); del.mockResolvedValue({ data: {} }); put.mockResolvedValue({ data: {} })
})
afterEach(cleanup)

describe("JournalEntriesTab review", () => {
  it("offers Post only on drafts someone else made", async () => {
    show()
    await screen.findByText("JE-1")
    expect(screen.getByText("Awaiting another person")).toBeTruthy()
    expect(screen.getAllByText("Post")).toHaveLength(1)
    fireEvent.click(screen.getByText("Post"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/accounting/journal-entries/2/post"))
  })

  it("hides Post and Reverse without ACCOUNTING_ADMIN", async () => {
    perms = new Set(["ACCOUNTING_READ", "ACCOUNTING_MANAGE"])
    show()
    await screen.findByText("JE-1")
    expect(screen.queryByText("Post")).toBeNull()
    expect(screen.queryByText("Reverse")).toBeNull()
    expect(screen.queryByText("Awaiting another person")).toBeNull()
  })

  it("drafts a reversal and says a different person must post it", async () => {
    show()
    await screen.findByText("JE-3")
    fireEvent.click(screen.getByText("Reverse"))
    fireEvent.click(screen.getByText("Draft reversal"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/accounting/journal-entries/3/reverse",
      expect.objectContaining({ reversalDate: expect.any(String) })))
    expect(await screen.findByText(/Reversal of JE-3 drafted/)).toBeTruthy()
  })

  it("edits a draft a person made in the same form, and saves it with a PUT", async () => {
    const withLines = { ...j("1", "JE-1", "DRAFT", "me"), lines: [
      { id: "l1", accountId: "acc1", accountCode: "1000", accountName: "Bank", description: "", debitAmount: 100, creditAmount: 0 },
      { id: "l2", accountId: "acc2", accountCode: "4000", accountName: "Sales", description: "", debitAmount: 0, creditAmount: 100 }] }
    get.mockImplementation((url: string) => Promise.resolve({ data: { data:
      url.includes("journal-entries") ? { content: [withLines, j("3", "JE-3", "POSTED", null)], totalElements: 2 } : [] } }))
    show()
    fireEvent.click(await screen.findByRole("button", { name: "Edit draft JE-1" }))
    expect(screen.getByText("Edit JE-1")).toBeTruthy()
    fireEvent.change(screen.getByDisplayValue("Desc JE-1"), { target: { value: "Corrected description" } })
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }))
    await waitFor(() => expect(put).toHaveBeenCalled())
    expect(put.mock.calls[0][0]).toBe("/api/v1/accounting/journal-entries/1")
    expect(put.mock.calls[0][1]).toMatchObject({ entryDate: "2026-10-01", description: "Corrected description",
      lines: [{ accountId: "acc1", debitAmount: 100, creditAmount: 0 }, { accountId: "acc2", debitAmount: 0, creditAmount: 100 }] })
    expect(post).not.toHaveBeenCalled()
    expect((await screen.findByText(/JE-1 updated. A different person must post it/)).textContent).toBeTruthy()
  })

  it("offers Edit only on a person's draft, and only with the manage permission", async () => {
    const sys = j("4", "JE-4", "DRAFT", null)
    const rev = { ...j("5", "JE-5", "DRAFT", "me"), reversesEntryId: "3" }
    get.mockImplementation((url: string) => Promise.resolve({ data: { data:
      url.includes("journal-entries") ? { content: [j("1", "JE-1", "DRAFT", "me"), sys, rev, j("3", "JE-3", "POSTED", null)], totalElements: 4 } : [] } }))
    show()
    await screen.findByText("JE-1")
    expect(screen.getAllByRole("button", { name: /^Edit draft/ })).toHaveLength(1)
    cleanup(); perms = new Set(["ACCOUNTING_READ"])
    show()
    await screen.findByText("JE-1")
    expect(screen.queryByRole("button", { name: /^Edit draft/ })).toBeNull()
  })

  it("discards a draft after confirmation", async () => {
    vi.spyOn(window, "confirm").mockReturnValue(true)
    show()
    await screen.findByText("JE-2")
    fireEvent.click(screen.getByLabelText("Discard draft JE-2"))
    await waitFor(() => expect(del).toHaveBeenCalledWith("/api/v1/accounting/journal-entries/2"))
  })
})

describe("JournalEntriesTab search, filters and paging (audit 1.9)", () => {
  const lastJournalUrl = () => (get.mock.calls.map(c => String(c[0])).filter(u => u.includes("journal-entries")).pop() ?? "")

  it("asks for the first page of 25 and says how many there are", async () => {
    get.mockImplementation((url: string) => Promise.resolve({ data: { data:
      url.includes("journal-entries") ? { content: journals, totalElements: 130 } : [] } }))
    show()
    await screen.findByText("JE-1")
    expect(lastJournalUrl()).toBe("/api/v1/accounting/journal-entries?page=0&size=25")
    expect(screen.getByTestId("page-summary").textContent).toBe("1–25 of 130")
  })

  it("moves to the next page", async () => {
    get.mockImplementation((url: string) => Promise.resolve({ data: { data:
      url.includes("journal-entries") ? { content: journals, totalElements: 130 } : [] } }))
    show()
    await screen.findByText("JE-1")
    fireEvent.click(screen.getByLabelText("Next page"))
    await waitFor(() => expect(lastJournalUrl()).toContain("page=1"))
    await waitFor(() => expect(screen.getByTestId("page-summary").textContent).toBe("26–50 of 130"))
  })

  it("sends the search text, dates, status and account, and goes back to page 1", async () => {
    show()
    await screen.findByText("JE-1")
    fireEvent.change(screen.getByLabelText("Search"), { target: { value: "acme" } })
    fireEvent.change(screen.getByLabelText("From date"), { target: { value: "2026-03-01" } })
    fireEvent.change(screen.getByLabelText("To date"), { target: { value: "2026-03-31" } })
    fireEvent.click(screen.getByRole("button", { name: "Posted" }))
    await waitFor(() => expect(lastJournalUrl()).toBe(
      "/api/v1/accounting/journal-entries?status=POSTED&from=2026-03-01&to=2026-03-31&q=acme&page=0&size=25"), { timeout: 2000 })
  })

  it("does not ask the server for a range that runs backwards", async () => {
    show()
    await screen.findByText("JE-1")
    const before = get.mock.calls.length
    fireEvent.change(screen.getByLabelText("From date"), { target: { value: "2026-04-01" } })
    fireEvent.change(screen.getByLabelText("To date"), { target: { value: "2026-03-01" } })
    expect((await screen.findByRole("alert")).textContent).toMatch(/after the 'to' date/)
    expect(get.mock.calls.slice(before).some(c => String(c[0]).includes("from=2026-04-01&to=2026-03-01"))).toBe(false)
  })

  it("clears every filter", async () => {
    show()
    await screen.findByText("JE-1")
    fireEvent.change(screen.getByLabelText("From date"), { target: { value: "2026-03-01" } })
    fireEvent.click(await screen.findByText("Clear filters"))
    await waitFor(() => expect(lastJournalUrl()).toBe("/api/v1/accounting/journal-entries?page=0&size=25"))
    expect((screen.getByLabelText("From date") as HTMLInputElement).value).toBe("")
  })
  it("shows a journal's supporting documents when it is opened", async () => {
    get.mockImplementation((url: string) => Promise.resolve({ data: { data:
      url.endsWith("/attachments") ? [{ id: "a1", fileName: "proof.pdf", contentType: "application/pdf", sizeBytes: 100, uploadedAt: "2026-10-02T00:00:00Z" }]
        : url.includes("journal-entries") ? { content: journals, totalElements: 3 } : [] } }))
    show()
    fireEvent.click(await screen.findByText("JE-3"))
    expect(await screen.findByText("proof.pdf")).toBeTruthy()
    expect(get).toHaveBeenCalledWith("/api/v1/accounting/journal-entries/3/attachments")
  })
})
