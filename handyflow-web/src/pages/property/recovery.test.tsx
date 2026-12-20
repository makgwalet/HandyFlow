import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import RecoveryPanel from "./RecoveryPanel"
import { recoveriesApi, type RecoveryRun } from "../../api/propertyRecoveries.api"

vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
vi.mock("../../api/propertyRecoveries.api", () => ({ recoveriesApi: { properties: vi.fn(), pool: vi.fn(), run: vi.fn(), saveItem: vi.fn(), removeItem: vi.fn(), calculate: vi.fn(), post: vi.fn() } }))

const run = (o: Partial<RecoveryRun> = {}): RecoveryRun => ({ id: "r1", year: 2025, basis: "AREA", capPercent: null, poolTotal: 150000, status: "DRAFT", warning: null, totalCharge: 5000, totalRefundDue: 400,
  lines: [{ leaseId: "l1", lessee: "Shop Co", unit: "Mall / Shop 1", sharePercent: 25, shareAmount: 37500, billed: 32500, trueUp: 5000, charge: 5000, outcome: "CHARGE", problem: null },
          { leaseId: "l2", lessee: "Cafe Co", unit: "Mall / Shop 2", sharePercent: 10, shareAmount: 15000, billed: 15400, trueUp: -400, charge: 0, outcome: "REFUND_DUE", problem: null }], ...o })

const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><RecoveryPanel /></QueryClientProvider>)

describe("RecoveryPanel", () => {
  afterEach(() => cleanup())
  beforeEach(() => {
    vi.clearAllMocks()
    ;(recoveriesApi.properties as any).mockResolvedValue([{ id: "p1", name: "Mall" }])
    ;(recoveriesApi.pool as any).mockResolvedValue({ year: 2025, items: [{ id: "i1", category: "Security", amount: 150000, recoverable: true, note: null }], recoverableTotal: 150000, notRecoverable: 0 })
  })

  it("shows the reconciliation with tenants owed back", async () => {
    (recoveriesApi.run as any).mockResolvedValue(run())
    wrap()
    await screen.findByText("Mall")
    fireEvent.change(screen.getByLabelText("Recovery property"), { target: { value: "p1" } })
    expect(await screen.findByText("Owed back")).toBeTruthy()
    expect(screen.getAllByText("To charge").length).toBe(2)
  })

  it("blocks posting when shares are over 100%", async () => {
    (recoveriesApi.run as any).mockResolvedValue(run({ warning: "The tenants' shares add up to more than 100%" }))
    wrap()
    await screen.findByText("Mall")
    fireEvent.change(screen.getByLabelText("Recovery property"), { target: { value: "p1" } })
    expect(await screen.findByText(/more than 100%/)).toBeTruthy()
    expect(screen.queryByText("Post charges")).toBeNull()
  })

  it("sends the chosen basis and cap", async () => {
    (recoveriesApi.run as any).mockResolvedValue(null); (recoveriesApi.calculate as any).mockResolvedValue(run())
    wrap()
    await screen.findByText("Mall")
    fireEvent.change(screen.getByLabelText("Recovery property"), { target: { value: "p1" } })
    await screen.findByText("Security")
    fireEvent.change(screen.getByLabelText("Recovery cap"), { target: { value: "10" } })
    fireEvent.click(screen.getByText("Work out reconciliation"))
    await waitFor(() => expect(recoveriesApi.calculate).toHaveBeenCalledWith("p1", expect.any(Number), { basis: "AREA", capPercent: 10 }))
  })
})
