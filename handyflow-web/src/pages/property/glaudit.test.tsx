// The GL audit panel: shows what differs, and the range can only be confirmed with a note.
import { describe, it, expect, vi, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const posts: { url: string; body: unknown }[] = []
const run = { id: "r1", status: "DRY_RUN", checked: 120, matching: 118, differing: 2, missing: 0, duplicates: 0, orphans: 0, earliest: "2026-03-01", latest: "2026-11-01", originalDebit: 600, proposedDebit: 600,
  accountEffect: [{ account: "4100", original: -600, proposed: 0 }, { account: "4000", original: 0, proposed: -600 }], codesUsed: "receivables 1100, rent 4000", createdAt: "2026-12-20T08:00:00Z", confirmedFrom: null, confirmedTo: null, confirmedAt: null, confirmNote: null }
const item = { txId: "t1", txType: "CHARGE", chargeType: "TURNOVER", txDate: "2026-03-01", issue: "DIFFERENT", sourceKey: "k", entryNumber: "JE-001", entryStatus: "POSTED", original: "1100 Dr 300; 4100 Cr 300", proposed: "1100 Dr 300; 4000 Cr 300", amount: 300 }
vi.mock("../../api/client", () => ({ apiClient: {
  get: vi.fn(async (url: string) => ({ status: 200, data: { data: url.endsWith("/items") ? [item] : [run] } })),
  post: vi.fn(async (url: string, body: unknown) => { posts.push({ url, body }); return { status: 200, data: { data: run } } }),
} }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
vi.mock("../agriculture/agDownload", () => ({ downloadFile: vi.fn() }))
import GlAuditPanel from "./GlAuditPanel"
afterEach(() => { cleanup(); posts.length = 0 })
const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><GlAuditPanel /></QueryClientProvider>)

describe("GL audit panel", () => {
  it("shows the counts, the affected accounts and the first differences", async () => {
    wrap()
    await waitFor(() => expect(screen.getByText("Posted differently")).toBeTruthy())
    expect(screen.getByText("118")).toBeTruthy()
    expect(await screen.findByText("JE-001")).toBeTruthy()
    expect(screen.getByText(/1100 Dr 300; 4000 Cr 300/)).toBeTruthy()
    expect(screen.getByText(/Nothing has been re-posted|does not re-post/)).toBeTruthy()
  })
  it("confirming the range needs both dates and a note", async () => {
    wrap()
    const btn = (await screen.findByText("Confirm range")) as HTMLButtonElement
    expect(btn.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("From"), { target: { value: "2026-03-01" } })
    fireEvent.change(screen.getByLabelText("To"), { target: { value: "2026-12-31" } })
    expect(btn.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("What you reviewed"), { target: { value: "Read all 2 items" } })
    expect(btn.disabled).toBe(false)
    fireEvent.click(btn)
    await waitFor(() => expect(posts.length).toBe(1))
    expect(posts[0].url).toContain("/runs/r1/confirm")
    expect(posts[0].body).toEqual({ from: "2026-03-01", to: "2026-12-31", note: "Read all 2 items" })
  })
})
