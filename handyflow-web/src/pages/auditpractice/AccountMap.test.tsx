// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { AccountMapSection } from "./EngagementPlanning"
import { accountProblem, importNote } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1/accounts"
const acc = (o: any = {}) => ({ id: "a1", accountCode: "1000", accountName: "Bank", fsCaption: "Cash", inScope: true, scopeReason: null, riskId: null, riskArea: null, ...o })
const overview = { accounts: [acc(), acc({ id: "a2", accountCode: "1010", accountName: "Petty cash", inScope: false, scopeReason: "Below trivial" })], captions: [{ caption: "Cash", accounts: 2, inScope: 1 }] }
function wire(o: any) {
  api.get.mockImplementation((u: string) => u.endsWith("/accounts") ? ok(o) : ok([{ id: "r1", area: "Cash" }]))
  api.post.mockResolvedValue({ data: {} }); api.put.mockResolvedValue({ data: {} }); api.delete.mockResolvedValue({ data: {} })
}

describe("account map helpers", () => {
  it("needs a reason when out of scope", () => {
    expect(accountProblem("1", "Bank", "Cash", false, " ")).toMatch(/out of scope/)
    expect(accountProblem("1", "Bank", "Cash", false, "Trivial")).toBeNull()
    expect(accountProblem("", "Bank", "Cash", true, "")).toMatch(/code/)
  })
  it("words the result of a paste", () => {
    expect(importNote({ added: 5, skippedExisting: 0, problems: [] })).toBe("5 added.")
    expect(importNote({ added: 3, skippedExisting: 2, problems: ["Line 4: x"] })).toBe("3 added, 2 already on the engagement, 1 not read: Line 4: x.")
  })
})

describe("AccountMapSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("groups accounts by statement line and shows the scope reason", async () => {
    wire(overview)
    wrap(<AccountMapSection id="e1" status="PLANNING" manage />)
    expect(await screen.findByText(/2 accounts, 1 in scope/)).toBeTruthy()
    expect(screen.getByText(/Out of scope: Below trivial/)).toBeTruthy()
  })

  it("adds pasted accounts and reports skipped and unreadable lines", async () => {
    wire({ accounts: [], captions: [] })
    api.post.mockResolvedValue({ data: { data: { added: 2, skippedExisting: 1, problems: ["Line 3: Enter the account name"] } } })
    wrap(<AccountMapSection id="e1" status="PLANNING" manage />)
    await screen.findByText("No accounts mapped yet.")
    fireEvent.change(screen.getByLabelText("Paste accounts"), { target: { value: "1000,Bank,Cash" } })
    fireEvent.click(screen.getByText("Add pasted accounts"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/import`, { text: "1000,Bank,Cash" }))
    expect(await screen.findByText(/2 added, 1 already on the engagement, 1 not read/)).toBeTruthy()
  })

  it("changes an account: out of scope needs its reason", async () => {
    wire(overview)
    wrap(<AccountMapSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Change 1000"))
    fireEvent.click(screen.getByLabelText("In scope"))
    expect((screen.getByText("Save account") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Why out of scope"), { target: { value: "Trivial" } })
    fireEvent.change(screen.getByLabelText("Account risk"), { target: { value: "r1" } })
    fireEvent.click(screen.getByText("Save account"))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith(`${B}/a1`, { accountCode: "1000", accountName: "Bank", fsCaption: "Cash", inScope: false, scopeReason: "Trivial", riskId: "r1" }))
  })

  it("shows the server's refusal when a code is already there", async () => {
    wire(overview)
    wrap(<AccountMapSection id="e1" status="PLANNING" manage />)
    fireEvent.click(await screen.findByText("Change 1000"))
    api.put.mockRejectedValue({ response: { data: { message: "That account code is already on the engagement" } } })
    fireEvent.click(screen.getByText("Save account"))
    expect(await screen.findByText(/already on the engagement/)).toBeTruthy()
  })

  it("is read-only when completed or without manage rights", async () => {
    wire(overview)
    wrap(<AccountMapSection id="e1" status="COMPLETED" manage />)
    await screen.findByText(/2 accounts/)
    expect(screen.queryByLabelText("Paste accounts")).toBeNull()
    expect(screen.queryByText("Change 1000")).toBeNull()
    cleanup()
    wrap(<AccountMapSection id="e1" status="PLANNING" manage={false} />)
    await screen.findByText(/2 accounts/)
    expect(screen.queryByText("Remove 1000")).toBeNull()
  })
})
