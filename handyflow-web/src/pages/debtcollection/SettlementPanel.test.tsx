// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import SettlementPanel from "./SettlementPanel"

vi.mock("../../store/auth.store", () => ({ useAuthStore: (sel: any) => sel({ user: { userId: "u1" } }) }))
const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const soon = new Date(Date.now() + 30 * 86400000).toISOString().split("T")[0]
const offer = (o: any = {}) => ({ id: "o1", caseId: "c1", status: "PENDING", outstandingAtOffer: 1000, offeredAmount: 600, discountAmount: 400, discountPercent: 40, validUntil: "2027-01-08", reason: "Agreed by phone", requestedBy: "u2", requestedAt: "2026-12-09T08:00:00Z", decidedBy: null, decidedAt: null, decisionNote: null, progress: "WAITING", paidSinceApproval: 0, stillToPay: 600, ...o })
function mount(list: any[], p: { manage?: boolean; admin?: boolean } = {}) {
  api.get.mockResolvedValue({ data: { data: list } }); api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><SettlementPanel caseId="c1" outstanding={1000} canManage={p.manage ?? true} canAdmin={p.admin ?? false} /></QueryClientProvider>)
}
describe("SettlementPanel", () => {
  beforeEach(() => { api.get.mockReset(); api.post.mockReset() })
  afterEach(() => cleanup())
  it("hides itself for a reader when there are no offers", async () => {
    mount([], { manage: false })
    await waitFor(() => expect(api.get).toHaveBeenCalled())
    await waitFor(() => expect(screen.queryByText("Settlement offers")).toBeNull())
  })
  it("sends a new offer with the amount, date and reason", async () => {
    mount([])
    fireEvent.click(await screen.findByText("Make an offer"))
    fireEvent.change(screen.getByLabelText("Amount the debtor will pay"), { target: { value: "600" } })
    fireEvent.change(screen.getByLabelText("Open until"), { target: { value: soon } })
    fireEvent.change(screen.getByLabelText("Reason for the offer"), { target: { value: "Agreed by phone" } })
    expect(screen.getByText(/R 400,00 less than/)).toBeTruthy()
    fireEvent.click(screen.getByText("Send for approval"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/cases/c1/settlement-offers", { offeredAmount: 600, validUntil: soon, reason: "Agreed by phone" }))
  })
  it("keeps Send disabled for an offer at the balance", async () => {
    mount([])
    fireEvent.click(await screen.findByText("Make an offer"))
    fireEvent.change(screen.getByLabelText("Amount the debtor will pay"), { target: { value: "1000" } })
    expect((screen.getByText("Send for approval") as HTMLButtonElement).disabled).toBe(true)
    expect(screen.getByText(/must be less than/)).toBeTruthy()
  })
  it("does not offer a new offer while one is live", async () => {
    mount([offer()])
    expect(await screen.findByText("Waiting for a decision")).toBeTruthy()
    expect(screen.queryByText("Make an offer")).toBeNull()
  })
  it("lets a supervisor approve someone else's offer", async () => {
    mount([offer()], { admin: true })
    fireEvent.click(await screen.findByText("Approve"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/settlement-offers/o1/approve", {}))
  })
  it("needs a reason to decline", async () => {
    mount([offer()], { admin: true })
    fireEvent.click(await screen.findByText("Decline"))
    const send = screen.getByText("Send") as HTMLButtonElement
    expect(send.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason for declining"), { target: { value: "Debtor can pay more" } })
    fireEvent.click(send)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/settlement-offers/o1/reject", { note: "Debtor can pay more" }))
  })
  it("lets only the requester cancel", async () => {
    mount([offer({ requestedBy: "u1" })])
    fireEvent.click(await screen.findByText("Cancel my offer"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/settlement-offers/o1/cancel", {}))
  })
  it("hides Cancel from someone else", async () => {
    mount([offer({ requestedBy: "u2" })])
    await screen.findByText("Waiting for a decision")
    expect(screen.queryByText("Cancel my offer")).toBeNull()
  })
  it("shows payment progress and lets a supervisor close an approved offer", async () => {
    mount([offer({ status: "APPROVED", progress: "OPEN", paidSinceApproval: 200, stillToPay: 400 })], { admin: true })
    expect(await screen.findByText(/Open: payment still due/)).toBeTruthy()
    expect(screen.getByText(/still to pay R 400,00/)).toBeTruthy()
    fireEvent.click(screen.getByText("Close offer"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/settlement-offers/o1/close", {}))
  })
  it("shows the server's message when saving fails", async () => {
    mount([offer()], { admin: true })
    api.post.mockRejectedValue({ response: { data: { message: "A different supervisor must approve this offer." } } })
    fireEvent.click(await screen.findByText("Approve"))
    expect(await screen.findByText("A different supervisor must approve this offer.")).toBeTruthy()
  })
})
