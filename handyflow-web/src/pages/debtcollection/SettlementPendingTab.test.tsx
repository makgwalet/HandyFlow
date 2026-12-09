// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import SettlementPendingTab from "./SettlementPendingTab"

const perm = vi.hoisted(() => ({ admin: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perm.admin }))
vi.mock("../../store/auth.store", () => ({ useAuthStore: (sel: any) => sel({ user: { userId: "u1" } }) }))
const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const row = (o: any = {}) => ({ caseNumber: "C-1", debtorName: "Acme", offer: { id: "o1", caseId: "c1", status: "PENDING", outstandingAtOffer: 1000, offeredAmount: 600, discountPercent: 40, validUntil: "2099-01-08", reason: "Agreed by phone", requestedBy: "u2", ...o } })
function mount(list: any[]) {
  api.get.mockResolvedValue({ data: { data: list } }); api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><SettlementPendingTab /></QueryClientProvider>)
}
describe("SettlementPendingTab", () => {
  beforeEach(() => { perm.admin = true; api.get.mockReset(); api.post.mockReset() })
  afterEach(() => cleanup())
  it("tells a non-admin they cannot decide, and loads nothing", () => {
    perm.admin = false
    mount([])
    expect(screen.getByText(/Only supervisors/)).toBeTruthy()
    expect(api.get).not.toHaveBeenCalled()
  })
  it("says when nothing is waiting", async () => {
    mount([])
    expect(await screen.findByText("No settlement offers are waiting.")).toBeTruthy()
  })
  it("lists waiting offers with case and debtor and approves one", async () => {
    mount([row()])
    expect(await screen.findByText("C-1")).toBeTruthy()
    expect(screen.getByText(/40.0% off/)).toBeTruthy()
    fireEvent.click(screen.getByText("Approve"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/settlement-offers/o1/approve", {}))
  })
  it("declines with a reason", async () => {
    mount([row()])
    fireEvent.click(await screen.findByText("Decline"))
    fireEvent.change(screen.getByLabelText("Reason for declining"), { target: { value: "Debtor can pay more" } })
    fireEvent.click(screen.getByText("Send"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/settlement-offers/o1/reject", { note: "Debtor can pay more" }))
  })
  it("shows Cancel only on the user's own offer", async () => {
    mount([row({ requestedBy: "u1" }), row({ id: "o2", requestedBy: "u2" })])
    await screen.findAllByText("Approve")
    expect(screen.getAllByText("Cancel my offer").length).toBe(1)
  })
})
