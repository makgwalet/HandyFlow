import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import SchemePanel from "./SchemePanel"
import { schemesApi } from "../../api/propertySchemes.api"

vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
vi.mock("../../api/propertySchemes.api", () => ({ schemesApi: { properties: vi.fn(), units: vi.fn(), get: vi.fn(), create: vi.fn(), members: vi.fn(), addMember: vi.fn(), budget: vi.fn(), saveLine: vi.fn(), raise: vi.fn(), special: vi.fn(), receipt: vi.fn() } }))

const scheme = (o = {}) => ({ id: "s1", propertyId: "p1", name: "Oak Court", quotaTotal: 100, quotaProblem: null, members: 2, ...o })
const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><SchemePanel /></QueryClientProvider>)

describe("SchemePanel", () => {
  afterEach(() => cleanup())
  beforeEach(() => {
    vi.clearAllMocks()
    ;(schemesApi.properties as any).mockResolvedValue([{ id: "p1", name: "Oak Court" }])
    ;(schemesApi.units as any).mockResolvedValue([]); (schemesApi.budget as any).mockResolvedValue({ year: 2026, lines: [], operating: 120000, reserve: 12000 })
    ;(schemesApi.members as any).mockResolvedValue([
      { id: "m1", unitId: "u1", unit: "1", name: "A Owner", email: null, phone: null, quota: 50, active: true, charges: 3000, receipts: 0, balance: 3000, monthsInArrears: 3 },
      { id: "m2", unitId: "u2", unit: "2", name: "B Owner", email: null, phone: null, quota: 50, active: true, charges: 1000, receipts: 1000, balance: 0, monthsInArrears: 0 }])
  })

  it("shows arrears for a member three months behind", async () => {
    (schemesApi.get as any).mockResolvedValue(scheme())
    wrap()
    await screen.findByText("Oak Court")
    fireEvent.change(screen.getByLabelText("Scheme property"), { target: { value: "p1" } })
    expect(await screen.findByText("3 months behind")).toBeTruthy()
    expect(screen.getByText("Up to date")).toBeTruthy()
  })

  it("blocks levies when quotas are wrong", async () => {
    (schemesApi.get as any).mockResolvedValue(scheme({ quotaTotal: 90, quotaProblem: "The participation quotas add up to 90%, not 100%." }))
    wrap()
    await screen.findByText("Oak Court")
    fireEvent.change(screen.getByLabelText("Scheme property"), { target: { value: "p1" } })
    expect(await screen.findByText(/not 100%/)).toBeTruthy()
    const btn = await screen.findByText(/Raise \d{4}-\d{2} levies/)
    expect((btn as HTMLButtonElement).disabled).toBe(true)
  })

  it("raises the month's levies", async () => {
    (schemesApi.get as any).mockResolvedValue(scheme()); (schemesApi.raise as any).mockResolvedValue({ year: 2026, month: 1, raised: 4, alreadyRaised: 0, total: 11000 })
    wrap()
    await screen.findByText("Oak Court")
    fireEvent.change(screen.getByLabelText("Scheme property"), { target: { value: "p1" } })
    fireEvent.click(await screen.findByText(/Raise \d{4}-\d{2} levies/))
    await waitFor(() => expect(schemesApi.raise).toHaveBeenCalledWith("p1", "s1", expect.any(Number), expect.any(Number)))
  })
})
