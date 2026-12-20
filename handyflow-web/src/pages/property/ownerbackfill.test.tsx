// Owner statement back-fill and the accounting check (PR-23).
import { describe, it, expect, vi, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const calls: { url: string; body?: unknown }[] = []
let run: Record<string, unknown> = { id: "r1", status: "DRY_RUN", items: 2, blocked: 0, earliest: "2026-10-01", latest: "2026-11-05", confirmedFrom: null, confirmedTo: null, confirmNote: null, posted: null, failed: null, createdAt: "2026-12-20T08:00:00Z" }
vi.mock("../../api/client", () => ({ apiClient: {
  get: vi.fn(async (url: string) => {
    if (url.endsWith("/check")) return { status: 200, data: { data: { issued: 5, paid: 2, issueMissing: 2, paidMissing: 0, failed: 0, enabled: true, missing: [] } } }
    if (url.endsWith("/runs")) return { status: 200, data: { data: [run] } }
    if (url.endsWith("/items")) return { status: 200, data: { data: [{ statementId: "s1", event: "ISSUE", journalDate: "2026-10-01", owner: "Mr Dube", number: "OS-1", amount: 1000, problem: null, outcome: null }] } }
    return { status: 200, data: { data: [] } }
  }),
  post: vi.fn(async (url: string, body: unknown) => { calls.push({ url, body }); return { status: 200, data: { data: run } } }),
} }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
vi.mock("../../api/bankAccounts", () => ({ fetchBankAccounts: async () => [{ id: "b1", bankName: "FNB", accountName: "Trust", active: true }] }))
import OwnerBackfillPanel from "./OwnerBackfillPanel"
afterEach(() => { cleanup(); calls.length = 0 })
const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><OwnerBackfillPanel /></QueryClientProvider>)

describe("owner back-fill", () => {
  it("shows what is missing and the dry run list", async () => {
    wrap()
    expect(await screen.findByText("Issue journal missing")).toBeTruthy()
    expect(await screen.findByText("Mr Dube")).toBeTruthy()
    expect(screen.getByText("Dry run: nothing posted")).toBeTruthy()
  })
  it("confirms a range only with dates and a note", async () => {
    wrap()
    const btn = (await screen.findByText("Confirm range")) as HTMLButtonElement
    expect(btn.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Range from"), { target: { value: "2026-09-30" } })
    fireEvent.change(screen.getByLabelText("Range to"), { target: { value: "2026-11-30" } })
    fireEvent.change(screen.getByLabelText("Review note"), { target: { value: "Read all lines" } })
    fireEvent.click(screen.getByText("Confirm range"))
    await waitFor(() => expect(calls.length).toBe(1))
    expect(calls[0].url).toContain("/runs/r1/confirm")
    expect(calls[0].body).toEqual({ from: "2026-09-30", to: "2026-11-30", note: "Read all lines" })
  })
  it("posts only after the range is confirmed", async () => {
    run = { ...run, status: "RANGE_CONFIRMED", confirmedFrom: "2026-09-30", confirmedTo: "2026-11-30", confirmNote: "Read all lines" }
    wrap()
    fireEvent.click(await screen.findByText("Post these journals"))
    await waitFor(() => expect(calls.length).toBe(1))
    expect(calls[0].url).toContain("/runs/r1/execute")
  })
})
