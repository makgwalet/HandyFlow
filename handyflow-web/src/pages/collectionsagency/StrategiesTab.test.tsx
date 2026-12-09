// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import StrategiesTab from "./StrategiesTab"

const perm = vi.hoisted(() => ({ admin: true, manage: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => (p === "COLLECTIONSAGENCY_ADMIN" ? perm.admin : perm.manage) }))
const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const strategy = (o: any = {}) => ({ id: "s1", name: "Standard", description: null, priority: 10, minBalance: null, maxBalance: null, minDays: null, maxDays: null, quietDays: 3, active: true, steps: [{ id: "st1", afterDays: 7, action: "CALL", instruction: null }], ...o })
const row = (o: any = {}) => ({ accountId: "a1", clientId: "c1", debtorName: "J Debtor", accountReference: "R-1", balance: 500, daysSincePlaced: 9, strategyName: "Standard", decision: "SUGGEST", stepId: "st1", stepDay: 7, action: "CALL", title: "Call: J Debtor (9 days since placement)", reason: null, ...o })
function mount(list: any[], rows: any[], p: { admin?: boolean; manage?: boolean } = {}) {
  perm.admin = p.admin ?? true; perm.manage = p.manage ?? true
  api.get.mockImplementation((url: string) => Promise.resolve({ data: { data: url.endsWith("/suggestions") ? { rows, total: rows.length, truncated: false, hasCollectorProfile: true } : list } }))
  api.post.mockResolvedValue({ data: {} }); api.put.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><StrategiesTab /></QueryClientProvider>)
}
describe("agency StrategiesTab", () => {
  beforeEach(() => { api.get.mockReset(); api.post.mockReset(); api.put.mockReset() })
  afterEach(() => cleanup())
  it("says nothing is suggested until a strategy exists, and does not ask for suggestions", async () => {
    mount([], [])
    expect(await screen.findByText(/No strategies yet/)).toBeTruthy()
    expect(api.get.mock.calls.some(c => String(c[0]).endsWith("/suggestions"))).toBe(false)
  })
  it("lists the next step for an account and marks it done", async () => {
    mount([strategy()], [row()])
    expect(await screen.findByText(/Call: J Debtor/)).toBeTruthy()
    fireEvent.click(screen.getByText("Done"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/collections-agency/strategies/accounts/a1/steps/st1/done"))
  })
  it("hides accounts with nothing to do until asked", async () => {
    mount([strategy()], [row(), row({ accountId: "a2", debtorName: "Quiet Co", decision: "SKIP", stepId: null, title: null, reason: "A dispute is open." })])
    await screen.findByText(/Call: J Debtor/)
    expect(screen.queryByText("Quiet Co")).toBeNull()
    fireEvent.click(screen.getByLabelText(/Show accounts with nothing to do/))
    expect(await screen.findByText(/Quiet Co/)).toBeTruthy()
    expect(screen.getByText("A dispute is open.")).toBeTruthy()
  })
  it("asks only for the caller's accounts when ticked", async () => {
    mount([strategy()], [row()])
    await screen.findByText(/Call: J Debtor/)
    fireEvent.click(screen.getByLabelText(/Only my accounts/))
    await waitFor(() => expect(api.get).toHaveBeenCalledWith("/api/v1/collections-agency/strategies/suggestions", { params: { mine: true } }))
  })
  it("gives no Done button to someone who cannot manage", async () => {
    mount([strategy()], [row()], { admin: false, manage: false })
    await screen.findByText(/Call: J Debtor/)
    expect(screen.queryByText("Done")).toBeNull()
    expect(screen.queryByText("New strategy")).toBeNull()
  })
  it("shows the server's message when a step is no longer current", async () => {
    mount([strategy()], [row()])
    api.post.mockRejectedValue({ response: { data: { message: "That is no longer the next step for this account. Refresh the list." } } })
    fireEvent.click(await screen.findByText("Done"))
    expect(await screen.findByText(/no longer the next step/)).toBeTruthy()
  })
  it("saves a new strategy for an administrator", async () => {
    mount([], [])
    fireEvent.click(await screen.findByText("New strategy"))
    fireEvent.change(screen.getByLabelText("Strategy name"), { target: { value: "Early" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/collections-agency/strategies", expect.objectContaining({ name: "Early", priority: 10, quietDays: 3, steps: [{ afterDays: 7, action: "SEND_REMINDER", instruction: null }] })))
  })
  it("keeps Save disabled for two steps on the same day", async () => {
    mount([], [])
    fireEvent.click(await screen.findByText("New strategy"))
    fireEvent.change(screen.getByLabelText("Strategy name"), { target: { value: "Early" } })
    fireEvent.click(screen.getByText("Add a step"))
    fireEvent.change(screen.getByLabelText("Step 2 day"), { target: { value: "7" } })
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    expect(screen.getByText(/Two steps start on day 7/)).toBeTruthy()
  })
  it("switches a strategy off", async () => {
    mount([strategy()], [])
    fireEvent.click(await screen.findByText("Switch off"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/collections-agency/strategies/s1/active", { active: false }))
  })
})
