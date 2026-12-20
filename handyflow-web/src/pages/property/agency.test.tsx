import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import AgencyPanel from "./AgencyPanel"
import { agencyApi, type Rec } from "../../api/propertyAgency.api"

vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
vi.mock("../../api/propertyAgency.api", async () => {
  const actual = await vi.importActual<typeof import("../../api/propertyAgency.api")>("../../api/propertyAgency.api")
  return { ...actual, agencyApi: { owners: vi.fn(), mandates: vi.fn(), addMandate: vi.fn(), endMandate: vi.fn(), recs: vi.fn(), prepare: vi.fn(), signOff: vi.fn(), pack: vi.fn(), links: vi.fn(), invite: vi.fn(), revoke: vi.fn() } }
})

const rec = (o: Partial<Rec> = {}): Rec => ({ id: "r1", asOf: "2026-11-30", bankBalance: 100000, itemsNet: 0, adjustedBank: 100000, ownersLedger: 60000, depositsLedger: 30000, ledgerTotal: 100000, depositRegister: 40000,
  bankDifference: 0, depositDifference: 10000, note: null, status: "DRAFT", shortfall: false, items: [], signedAt: null, ...o })
const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><AgencyPanel /></QueryClientProvider>)

describe("AgencyPanel", () => {
  afterEach(() => cleanup())
  beforeEach(() => {
    vi.clearAllMocks()
    ;(agencyApi.mandates as any).mockResolvedValue([{ id: "m1", ownerId: "o1", owner: "Mr Owner", propertyId: null, property: null, kind: "FULL", start: "2026-01-01", end: "2027-01-31", noticeDays: 60, commissionPct: null, lettingFee: null, documentRef: null, status: "ACTIVE", state: "EXPIRING", endedOn: null }])
    ;(agencyApi.owners as any).mockResolvedValue([]); (agencyApi.links as any).mockResolvedValue([])
  })

  it("shows a shortfall in red words", async () => {
    (agencyApi.recs as any).mockResolvedValue([rec({ shortfall: true, bankDifference: -500 })])
    wrap()
    expect(await screen.findByText(/Short/)).toBeTruthy()
  })

  it("shows the deposits difference for information", async () => {
    (agencyApi.recs as any).mockResolvedValue([rec()])
    wrap()
    expect(await screen.findByText("Agrees")).toBeTruthy()
    expect(screen.getByText(/deposits on ended leases/)).toBeTruthy()
  })

  it("warns that a mandate is ending soon", async () => {
    (agencyApi.recs as any).mockResolvedValue([])
    wrap()
    expect(await screen.findByText("Ending soon")).toBeTruthy()
  })

  it("sends the bank balance and a reconciling item", async () => {
    (agencyApi.recs as any).mockResolvedValue([]); (agencyApi.prepare as any).mockResolvedValue(rec())
    wrap()
    fireEvent.change(await screen.findByLabelText("Bank statement balance"), { target: { value: "100000" } })
    fireEvent.click(screen.getByText("Add reconciling item"))
    fireEvent.change(screen.getByLabelText("Item amount 1"), { target: { value: "5000" } })
    fireEvent.change(screen.getByLabelText("Item text 1"), { target: { value: "Cheque deposit" } })
    fireEvent.click(screen.getByText("Work out reconciliation"))
    await waitFor(() => expect(agencyApi.prepare).toHaveBeenCalled())
    const arg = (agencyApi.prepare as any).mock.calls[0][0]
    expect(arg.bankBalance).toBe(100000)
    expect(arg.items).toEqual([{ kind: "DEPOSIT_IN_TRANSIT", amount: 5000, description: "Cheque deposit" }])
  })
})
