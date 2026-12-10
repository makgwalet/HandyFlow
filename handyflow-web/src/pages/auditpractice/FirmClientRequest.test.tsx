// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { PbcSection } from "./EngagementPlanning"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const E = "/api/v1/audit-practice/engagements/e1"
const item = (o: any = {}) => ({ id: "i1", ref: "PBC-001", title: "Debtors", description: null, fsCaption: null, requestedFrom: null, dueDate: null, status: "REQUESTED", overdue: false, lastNote: null, evidence: [], ...o })
const sentRow = { pbcItemId: "i1", requestId: "r1", reference: "AR-001", status: "SUBMITTED", dueDate: null, timesRejected: 1, overdue: false, sentAt: "2026-12-10T08:00:00Z" }
const view = { reference: "AR-001", status: "SUBMITTED", rounds: [{ roundNo: 1, kind: "SUBMISSION", note: "Attached", submittedAt: "2026-12-10T09:00:00Z", decision: null, decisionNote: null, files: [{ id: "f1", fileName: "debtors.xlsx" }] }], comments: [] }
function wire(sent: any[]) {
  api.get.mockImplementation((u: string) => {
    if (u === `${E}/pbc`) return ok({ items: [item()], otherEvidence: [], open: 1, overdue: 0 })
    if (u === `${E}/client-requests`) return ok(sent)
    if (u === `${E}/client-requests/i1`) return ok(view)
    return ok(null)
  })
  api.post.mockResolvedValue({ data: {} })
}
beforeEach(() => { api.get.mockReset(); api.post.mockReset() })
afterEach(cleanup)

describe("sending a request to the client", () => {
  it("offers to send an unsent request and posts it", async () => {
    wire([])
    wrap(<PbcSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByRole("button", { name: "Send PBC-001 to the client" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${E}/client-requests/i1`, {}))
  })
  it("does not offer it again once sent, and hides it without manage rights", async () => {
    wire([sentRow])
    wrap(<PbcSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/Sent to the company as AR-001/)
    expect(screen.queryByRole("button", { name: "Send PBC-001 to the client" })).toBeNull()
    cleanup(); wire([])
    wrap(<PbcSection id="e1" status="FIELDWORK" manage={false} />)
    await screen.findByText(/Debtors/)
    expect(screen.queryByRole("button", { name: /to the client/ })).toBeNull()
  })
})

describe("reviewing the client's answer", () => {
  it("shows the status and the files, and approves", async () => {
    wire([sentRow])
    wrap(<PbcSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/ready for you to review/)
    expect(screen.getByText(/sent back 1 time/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Review AR-001" }))
    await screen.findByText("Round 1")
    expect(screen.getByRole("button", { name: "Download debtors.xlsx" })).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Approve AR-001" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${E}/client-requests/i1/approve`, { text: "" }))
  })
  it("needs a reason to send back", async () => {
    wire([sentRow])
    wrap(<PbcSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByRole("button", { name: "Review AR-001" }))
    const back = await screen.findByRole("button", { name: "Send AR-001 back" }) as HTMLButtonElement
    expect(back.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Note for AR-001"), { target: { value: "Wrong period" } })
    expect(back.disabled).toBe(false)
    fireEvent.click(back)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${E}/client-requests/i1/send-back`, { text: "Wrong period" }))
  })
})
