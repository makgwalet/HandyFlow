// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import RefundRequestsPanel from "./RefundRequestsPanel"

const perm = vi.hoisted(() => ({ manage: true, admin: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => (p === "COLLECTIONSAGENCY_ADMIN" ? perm.admin : perm.manage) }))
vi.mock("../../store/auth.store", () => ({ useAuthStore: (sel: any) => sel({ user: { userId: "u1" } }) }))
const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const acct = { id: "a1", clientId: "c1", debtorName: "J Debtor", accountReference: "R-1", overpaidAmount: 80 }
const req = (o: any = {}) => ({ id: "r1", clientId: "c1", debtorAccountId: "a1", status: "PENDING", amount: 50, reason: "Paid twice", requestedBy: "u2", ...o })
function mount(over: any[], pending: any[], p: { manage?: boolean; admin?: boolean } = {}) {
  perm.manage = p.manage ?? true; perm.admin = p.admin ?? true
  api.get.mockImplementation((url: string) => Promise.resolve({ data: { data: url.endsWith("/overpayments") ? over : pending } }))
  api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><RefundRequestsPanel clientId="c1" /></QueryClientProvider>)
}
describe("RefundRequestsPanel", () => {
  beforeEach(() => { api.get.mockReset(); api.post.mockReset() })
  afterEach(() => cleanup())
  it("shows nothing when there is nothing to refund or approve", async () => {
    mount([], [])
    await waitFor(() => expect(api.get).toHaveBeenCalled())
    await new Promise(r => setTimeout(r, 30))
    expect(screen.queryByText(/Refund overpayments/)).toBeNull()
  })
  it("sends a refund request for the overpaid account", async () => {
    mount([acct], [])
    fireEvent.click(await screen.findByText("Refund"))
    fireEvent.change(screen.getByLabelText("Amount to refund"), { target: { value: "50" } })
    fireEvent.change(screen.getByLabelText("Reason for the refund"), { target: { value: "Debtor paid twice" } })
    fireEvent.click(screen.getByText("Send for approval"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/collections-agency/debtor-accounts/a1/refund-requests", { amount: 50, reason: "Debtor paid twice" }))
  })
  it("keeps Send disabled for more than the overpaid amount", async () => {
    mount([acct], [])
    fireEvent.click(await screen.findByText("Refund"))
    fireEvent.change(screen.getByLabelText("Amount to refund"), { target: { value: "90" } })
    fireEvent.change(screen.getByLabelText("Reason for the refund"), { target: { value: "Debtor paid twice" } })
    expect((screen.getByText("Send for approval") as HTMLButtonElement).disabled).toBe(true)
    expect(screen.getByText(/more than the overpaid/)).toBeTruthy()
  })
  it("hides the request form from someone who cannot manage", async () => {
    mount([acct], [], { manage: false, admin: false })
    await waitFor(() => expect(api.get).toHaveBeenCalled())
    await new Promise(r => setTimeout(r, 30))
    expect(screen.queryByText("Refund")).toBeNull()
  })
  it("approves someone else's request with a bank reference", async () => {
    mount([acct], [req()])
    fireEvent.click(await screen.findByText("Decide"))
    const approve = screen.getByText("Approve refund") as HTMLButtonElement
    expect(approve.disabled).toBe(true)
    expect(screen.queryByLabelText("Reason for approving your own request")).toBeNull()
    fireEvent.change(screen.getByLabelText("Bank payment reference"), { target: { value: "EFT-9" } })
    fireEvent.click(approve)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/collections-agency/refund-requests/r1/approve", { paymentReference: "EFT-9", selfApprovalReason: null }))
  })
  it("asks for a reason to approve your own request, and offers Cancel", async () => {
    mount([acct], [req({ requestedBy: "u1" })])
    fireEvent.click(await screen.findByText("Decide"))
    fireEvent.change(screen.getByLabelText("Bank payment reference"), { target: { value: "EFT-9" } })
    expect((screen.getByText("Approve refund") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason for approving your own request"), { target: { value: "only user" } })
    expect((screen.getByText("Approve refund") as HTMLButtonElement).disabled).toBe(false)
    expect(screen.getByText("Cancel my request")).toBeTruthy()
  })
  it("declines with a reason", async () => {
    mount([acct], [req()])
    fireEvent.click(await screen.findByText("Decide"))
    fireEvent.change(screen.getByLabelText("Reason for declining"), { target: { value: "Not owed back" } })
    fireEvent.click(screen.getByText("Decline"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/collections-agency/refund-requests/r1/reject", { note: "Not owed back" }))
  })
  it("shows the server's message when approval is refused", async () => {
    mount([acct], [req()])
    api.post.mockRejectedValue({ response: { data: { message: "The overpaid amount on this account has changed since the request (now R30)." } } })
    fireEvent.click(await screen.findByText("Decide"))
    fireEvent.change(screen.getByLabelText("Bank payment reference"), { target: { value: "EFT-9" } })
    fireEvent.click(screen.getByText("Approve refund"))
    expect(await screen.findByText(/has changed since the request/)).toBeTruthy()
  })
})
