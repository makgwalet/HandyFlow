// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { SharedWithAuditorsPanel } from "./SharedWithAuditorsPanel"

const perm = vi.hoisted(() => ({ share: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: () => perm.share, usePermission: () => perm.share }))
const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const ex = (o: any = {}) => ({ id: "11111111-aaaa", description: "Payment above limit", status: "OPEN", detectedAt: "2026-12-01T00:00:00Z", overdue: false, ...o })
const share = (o: any = {}) => ({ id: "s1", itemType: "CONTROL_EXCEPTION", itemId: "22222222-bbbb", reason: "Audit request", sharedByName: "Thandi", sharedAt: "2026-12-05T00:00:00Z", withdrawnAt: null, withdrawnByName: null, withdrawnReason: null, live: true, engagementId: null, ...o })
const eng = (o: any = {}) => ({ id: "en1", name: "FY2026 audit", firmName: "Smith & Co", status: "ACTIVE", ...o })
function wire(shares: any[], exceptions: any[], files: any[] = [], engagements: any[] = []) {
  api.get.mockImplementation((u: string, cfg?: any) => {
    if (u === "/api/v1/auditors/shares") return ok(shares)
    if (u === "/api/v1/auditors/engagements") return ok(engagements)
    if (u === "/api/v1/evidence") return ok(files)
    return ok(exceptions)
  })
  api.post.mockResolvedValue({ data: { data: {} } })
}

describe("SharedWithAuditorsPanel", () => {
  beforeEach(() => { Object.values(api).forEach(m => m.mockReset()); perm.share = true })
  afterEach(cleanup)

  it("says plainly that nothing is visible to auditors until shared", async () => {
    wire([], [])
    wrap(<SharedWithAuditorsPanel />)
    await screen.findByText(/They see no evidence or control exceptions until you share them here/)
  })

  it("shares a control exception only with a reason", async () => {
    wire([], [ex()])
    wrap(<SharedWithAuditorsPanel />)
    fireEvent.click(await screen.findByRole("button", { name: /Share exception 11111111/ }))
    const go = screen.getByRole("button", { name: "Confirm: share" }) as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Why it is shared"), { target: { value: "Needed for the audit" } })
    fireEvent.click(go)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/auditors/shares", { itemType: "CONTROL_EXCEPTION", itemId: "11111111-aaaa", reason: "Needed for the audit", engagementId: null }))
  })

  it("shares a file attached to an exception", async () => {
    wire([], [ex()], [{ id: "f1", fileName: "approval.pdf", createdAt: "2026-12-02T00:00:00Z" }])
    wrap(<SharedWithAuditorsPanel />)
    fireEvent.click(await screen.findByRole("button", { name: /Files 11111111/ }))
    fireEvent.click(await screen.findByRole("button", { name: "Share file approval.pdf" }))
    fireEvent.change(screen.getByLabelText("Why it is shared"), { target: { value: "Supports the exception" } })
    fireEvent.click(screen.getByRole("button", { name: "Confirm: share" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/auditors/shares", { itemType: "EVIDENCE", itemId: "f1", reason: "Supports the exception", engagementId: null }))
  })

  it("withdraws a live share with a reason and keeps withdrawn ones listed", async () => {
    wire([share(), share({ id: "s2", itemId: "33333333-cccc", live: false, withdrawnAt: "2026-12-07T00:00:00Z", withdrawnReason: "Sent in error" })], [])
    wrap(<SharedWithAuditorsPanel />)
    await screen.findByText(/Withdrawn/)
    fireEvent.click(screen.getByRole("button", { name: /Withdraw Control exception 22222222/ }))
    const go = screen.getByRole("button", { name: "Confirm: withdraw" }) as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Why it is withdrawn"), { target: { value: "No longer needed" } })
    fireEvent.click(go)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/auditors/shares/s1/withdraw", { reason: "No longer needed" }))
  })

  it("is read-only without the sharing permission", async () => {
    perm.share = false
    wire([share()], [ex()])
    wrap(<SharedWithAuditorsPanel />)
    await screen.findByText(/do not have permission to change it/)
    expect(screen.queryByRole("button", { name: /Withdraw/ })).toBeNull()
    expect(screen.queryByRole("button", { name: /Share exception/ })).toBeNull()
  })

  it("can limit a share to one engagement, and says which one a share is limited to", async () => {
    wire([share({ id: "s9", engagementId: "en1" })], [ex()], [], [eng(), eng({ id: "en2", name: "Old", status: "ARCHIVED" })])
    wrap(<SharedWithAuditorsPanel />)
    await screen.findByText(/only auditors on FY2026 audit \(Smith & Co\)/)
    fireEvent.click(await screen.findByRole("button", { name: /Share exception 11111111/ }))
    const sel = screen.getByLabelText("Who sees it") as HTMLSelectElement
    expect(Array.from(sel.options).map(o => o.textContent)).toEqual(["Every auditor of this business", "Only auditors on FY2026 audit (Smith & Co)"])
    fireEvent.change(sel, { target: { value: "en1" } })
    fireEvent.change(screen.getByLabelText("Why it is shared"), { target: { value: "For the FY2026 audit" } })
    fireEvent.click(screen.getByRole("button", { name: "Confirm: share" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/auditors/shares", { itemType: "CONTROL_EXCEPTION", itemId: "11111111-aaaa", reason: "For the FY2026 audit", engagementId: "en1" }))
  })
})
