// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import WriteOffRequestsPanel from "./WriteOffRequestsPanel"

vi.mock("../../store/auth.store", () => ({ useAuthStore: (sel: any) => sel({ user: { userId: "u1" } }) }))
const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const req = (o: any = {}) => ({ id: "r1", caseId: "c1", status: "PENDING", amount: 400, reason: "Debtor untraceable", requestedBy: "u1", requestedAt: "2026-12-01T08:00:00Z", decidedBy: null, decidedAt: null, decisionNote: null, ...o })
function mount(list: any[], admin = true) {
  api.get.mockResolvedValue({ data: { data: list } }); api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><WriteOffRequestsPanel caseId="c1" canAdmin={admin} /></QueryClientProvider>)
}
describe("WriteOffRequestsPanel", () => {
  beforeEach(() => { api.get.mockReset(); api.post.mockReset() })
  afterEach(() => cleanup())
  it("shows nothing when there are no requests", async () => {
    mount([])
    await waitFor(() => expect(api.get).toHaveBeenCalled())
    expect(screen.queryByText("Write-off requests")).toBeNull()
  })
  it("lets a supervisor approve a waiting request", async () => {
    mount([req()])
    expect(await screen.findByText("Waiting for a decision")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Approve write-off" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/write-off-requests/r1/approve", {}))
  })
  it("declines only with a reason", async () => {
    mount([req()])
    fireEvent.click(await screen.findByRole("button", { name: "Decline" }))
    const send = screen.getByRole("button", { name: "Send" }) as HTMLButtonElement
    expect(send.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason for declining"), { target: { value: "Debtor has now paid" } })
    fireEvent.click(send)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/write-off-requests/r1/reject", { note: "Debtor has now paid" }))
  })
  it("shows the server's refusal, for example the same person approving", async () => {
    mount([req()])
    api.post.mockRejectedValueOnce({ response: { data: { message: "The person who asked for this write-off cannot approve it. Ask another supervisor." } } })
    fireEvent.click(await screen.findByRole("button", { name: "Approve write-off" }))
    expect(await screen.findByRole("alert")).toBeTruthy()
    expect(screen.getByText(/cannot approve it/)).toBeTruthy()
  })
  it("gives no buttons to people who are not supervisors or for decided requests", async () => {
    mount([req(), req({ id: "r2", status: "APPROVED", decisionNote: "ok" })], false)
    await screen.findAllByText(/Debtor untraceable/)
    expect(screen.queryByRole("button", { name: "Approve write-off" })).toBeNull()
    cleanup(); mount([req({ status: "REJECTED", decisionNote: "paid" })], true)
    await screen.findByText("Declined")
    expect(screen.queryByRole("button", { name: "Approve write-off" })).toBeNull()
  })
  it("lets the requester cancel their own waiting request, and nobody else", async () => {
    mount([req({ requestedBy: "u1" })])
    fireEvent.click(await screen.findByRole("button", { name: "Cancel my request" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/write-off-requests/r1/cancel"))
    cleanup(); api.post.mockReset()
    mount([req({ requestedBy: "u2" })])
    await screen.findByText("Waiting for a decision")
    expect(screen.queryByRole("button", { name: "Cancel my request" })).toBeNull()
  })
})
