// Approvals, rules and privacy screens render with sample data; a sent-for-approval answer is recognised.
import { describe, it, expect, vi, afterEach, beforeEach } from "vitest"
import { render, screen, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const data: Record<string, unknown> = {}
vi.mock("../../api/client", () => ({
  apiClient: {
    get: vi.fn(async (url: string) => { const k = Object.keys(data).find(x => url.includes(x)); return { status: 200, data: { data: k ? data[k] : [] } } }),
    post: vi.fn(async () => ({ status: 200, data: {} })), put: vi.fn(async () => ({ status: 200, data: {} })),
  },
}))
let perms: string[] = ["PROPERTY_APPROVE", "PROPERTY_ADMIN", "PROPERTY_POPIA"]
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.includes(p) }))

import GovernanceTab from "./GovernanceTab"
import { isPending, propertyApi } from "../../api/propertyLedger.api"
import { apiClient } from "../../api/client"

const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
afterEach(cleanup)
beforeEach(() => { for (const k of Object.keys(data)) delete data[k]; perms = ["PROPERTY_APPROVE", "PROPERTY_ADMIN", "PROPERTY_POPIA"] })

describe("governance", () => {
  it("lists a waiting approval with approve and reject for an approver", async () => {
    data["/approvals"] = [{ id: "a1", kind: "WAIVER", leaseId: "l1", lessee: "Thandi", summary: "Waive 1500.00: goodwill", amount: 1500, status: "PENDING", requestedBy: "u1", requestedAt: "2026-12-20T05:00:00", decidedBy: null, decidedAt: null, note: null }]
    wrap(<GovernanceTab part="approvals" />)
    await waitFor(() => expect(screen.getByText("Waive 1500.00: goodwill")).toBeTruthy())
    expect(screen.getByText("Approve")).toBeTruthy(); expect(screen.getByText("Reject")).toBeTruthy()
  })

  it("hides approve and reject from someone without the approve permission", async () => {
    perms = []
    data["/approvals"] = [{ id: "a1", kind: "REFUND", leaseId: "l1", lessee: "T", summary: "Settle deposit", amount: 9000, status: "PENDING", requestedBy: "u1", requestedAt: "2026-12-20T05:00:00", decidedBy: null, decidedAt: null, note: null }]
    wrap(<GovernanceTab part="approvals" />)
    await waitFor(() => expect(screen.getByText("Settle deposit")).toBeTruthy())
    expect(screen.queryByText("Approve")).toBeNull()
  })

  it("shows the rules and the retention years", async () => {
    data["/governance/settings"] = { approveWaiverOver: 1000, approveRefundOver: null, approveRentChange: true, retentionYears: 5 }
    wrap(<GovernanceTab part="rules" />)
    await waitFor(() => expect(screen.getByDisplayValue("1000")).toBeTruthy())
    expect(screen.getByDisplayValue("5")).toBeTruthy()
  })

  it("shows the personal data log only with the POPIA permission", async () => {
    perms = []
    wrap(<GovernanceTab part="privacy" />)
    expect(screen.getByText(/need the POPIA permission/)).toBeTruthy()
  })

  it("recognises a 202 as waiting for approval", async () => {
    vi.mocked(apiClient.post).mockResolvedValueOnce({ status: 202, data: { data: "abc" } } as never)
    const r = await propertyApi.credit("l1", { chargeId: "c", amount: 5, reason: "x" })
    expect(isPending(r)).toBe(true)
  })
})
