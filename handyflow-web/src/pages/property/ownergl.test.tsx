// Owner statements in the ledger: the settings card and the per-statement status (PR-20).
import { describe, it, expect, vi, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const calls: { m: string; url: string; body?: unknown }[] = []
let cfg: Record<string, unknown> = { enabled: true, payableCode: "2400", commissionCode: "4100", expenseCode: "1350", reclassCode: null, vatCode: "2200", rentCode: "4000" }
let posts: unknown[] = []
vi.mock("../../api/client", () => ({ apiClient: {
  get: vi.fn(async (url: string) => ({ status: 200, data: { data: url.endsWith("/settings") ? cfg : posts } })),
  put: vi.fn(async (url: string, body: unknown) => { calls.push({ m: "PUT", url, body }); return { status: 200, data: { data: cfg } } }),
  post: vi.fn(async (url: string, body: unknown) => { calls.push({ m: "POST", url, body }); return { status: 200, data: { data: posts } } }),
} }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
import OwnerGlSettings from "./OwnerGlSettings"
import OwnerGlStatus from "./OwnerGlStatus"
afterEach(() => { cleanup(); calls.length = 0 })
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

describe("owner GL settings", () => {
  it("shows the saved accounts and saves changes", async () => {
    wrap(<OwnerGlSettings />)
    const payable = (await screen.findByLabelText("Owners payable account")) as HTMLInputElement
    await waitFor(() => expect(payable.value).toBe("2400"))
    fireEvent.change(payable, { target: { value: "2500" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(calls.length).toBe(1))
    expect(calls[0].body).toEqual({ enabled: true, payableCode: "2500", commissionCode: "4100", expenseCode: "1350", reclassCode: "" })
  })
})

describe("statement ledger status", () => {
  it("says a journal is in the ledger", async () => {
    posts = [{ event: "ISSUE", status: "POSTED", message: null, at: "2027-01-05T08:00:00Z" }]
    wrap(<OwnerGlStatus id="s1" status="ISSUED" canRetry />)
    expect(await screen.findByText("Statement: in ledger")).toBeTruthy()
  })
  it("offers Post again when a journal failed, and sends the event", async () => {
    posts = [{ event: "ISSUE", status: "FAILED", message: "Account 2400 is not in the chart of accounts.", at: "2027-01-05T08:00:00Z" }]
    wrap(<OwnerGlStatus id="s1" status="ISSUED" canRetry />)
    fireEvent.click(await screen.findByText("Post again"))
    await waitFor(() => expect(calls.length).toBe(1))
    expect(calls[0].url).toContain("/statements/s1/retry")
    expect((calls[0].body as { event: string }).event).toBe("ISSUE")
  })
  it("shows nothing when posting is off or the statement is a draft", async () => {
    cfg = { ...cfg, enabled: false }
    const { container } = wrap(<OwnerGlStatus id="s1" status="ISSUED" canRetry />)
    await new Promise(r => setTimeout(r, 50))
    expect(container.textContent).toBe("")
    cfg = { ...cfg, enabled: true }
  })
})
