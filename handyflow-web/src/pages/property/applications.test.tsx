import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import ApplicationsPanel from "./ApplicationsPanel"
import { applicationsApi, type Application } from "../../api/propertyApplications.api"

vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
vi.mock("../../api/propertyApplications.api", () => ({ applicationsApi: { listings: vi.fn(), list: vi.fn(), units: vi.fn(), check: vi.fn(), decide: vi.fn(), addListing: vi.fn(), setStatus: vi.fn(), linkLease: vi.fn() } }))

const app = (o: Partial<Application> = {}): Application => ({ id: "a1", listingId: "l1", unit: "Block A / 101", applicant: "Sipho Dlamini", email: "s@x.co.za", phone: null, idMasked: "*********3456", employer: "ACME", monthlyIncome: 30000, status: "NEW", consent: true, leaseId: null, decisionNote: null, createdAt: "2026-12-01T08:00:00Z", checks: [], ...o })
const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ApplicationsPanel /></QueryClientProvider>)

describe("ApplicationsPanel", () => {
  afterEach(() => cleanup())
  beforeEach(() => { vi.clearAllMocks(); (applicationsApi.listings as any).mockResolvedValue([]); (applicationsApi.units as any).mockResolvedValue([]) })

  it("shows an application and its masked id", async () => {
    (applicationsApi.list as any).mockResolvedValue([app()])
    wrap()
    fireEvent.click(await screen.findByText("Open"))
    expect(await screen.findByText(/\*\*\*\*3456/)).toBeTruthy()
  })

  it("hides the credit check form when the applicant has not agreed", async () => {
    (applicationsApi.list as any).mockResolvedValue([app({ consent: false })])
    wrap()
    fireEvent.click(await screen.findByText("Open"))
    expect(await screen.findByText(/has not agreed/)).toBeTruthy()
    expect(screen.queryByLabelText("Bureau score")).toBeNull()
  })

  it("saves a credit check", async () => {
    (applicationsApi.list as any).mockResolvedValue([app()]); (applicationsApi.check as any).mockResolvedValue([app()])
    wrap()
    fireEvent.click(await screen.findByText("Open"))
    fireEvent.change(await screen.findByLabelText("Bureau score"), { target: { value: "700" } })
    fireEvent.click(screen.getByText("Save credit check"))
    await waitFor(() => expect(applicationsApi.check).toHaveBeenCalledWith("a1", { kind: "CREDIT", score: "700", reportRef: "" }))
  })
})
