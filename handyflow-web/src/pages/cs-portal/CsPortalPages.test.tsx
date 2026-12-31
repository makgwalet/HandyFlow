// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { CsPortalHomePage } from "./CsPortalHomePage"
import { usePortalAuthStore } from "../../store/portalAuth.store"

const api = vi.hoisted(() => ({ clients: vi.fn(), overview: vi.fn() }))
vi.mock("../../api/csPortal.api", () => ({ csPortalApi: api }))

const overview = {
  client: { id: "c1", name: "Acme" },
  quotes: [{ id: "q1", quoteNumber: "CQ-000001", title: "Annual", status: "SENT", validUntil: "2099-01-01", total: 1150, lines: [{ serviceCode: "AFS", serviceName: "Annual financial statements", description: null, professional: 1000, disbursements: 0, vat: 150, total: 1150 }] }],
  agreements: [{ id: "a1", agreementNumber: "CA-000001", title: "Monthly", status: "ACTIVE", startDate: "2027-01-01", endDate: null, billingFrequency: "MONTHLY", billingAmount: 500, autoRenew: false, noticeDays: 30, scope: [], nextBills: [{ date: "2099-02-01", amount: 500 }] }],
  invoices: [{ invoiceNumber: "INV-1", status: "OVERDUE", billingDate: "2027-01-05", description: null, total: 500, paid: 0, credited: 0, outstanding: 500 }],
  outstanding: 500,
}
const at = (path: string, ui: React.ReactNode) => render(<QueryClientProvider client={new QueryClient()}><MemoryRouter initialEntries={[path]}><Routes><Route path="/compliance-services/portal/login" element={<div>login screen</div>} /><Route path="/compliance-services/portal/home" element={<div>home screen</div>} /><Route path="*" element={ui} /></Routes></MemoryRouter></QueryClientProvider>)

afterEach(cleanup)
beforeEach(() => { vi.clearAllMocks(); usePortalAuthStore.setState({ token: null, user: null }) })

describe("client portal screens", () => {
  it("shows the overview, then the quotes, agreements and invoices", async () => {
    usePortalAuthStore.setState({ token: "t", user: { portalUserId: "u1", email: "c@x.com", fullName: "Naledi Dube" } })
    api.clients.mockResolvedValue([{ id: "c1", name: "Acme" }])
    api.overview.mockResolvedValue(overview)
    at("/x", <CsPortalHomePage />)
    expect(await screen.findByText("Hello, Naledi")).toBeTruthy()
    expect(api.overview).toHaveBeenCalledWith("c1")
    expect(screen.getByText(/Invoice INV-1 has R 500.00 still owing/)).toBeTruthy()
    expect(screen.getByText(/Quote CQ-000001 is waiting/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Quotes" }))
    expect(screen.getByText("Annual financial statements")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Agreements" }))
    expect(screen.getByText(/every month/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Invoices" }))
    expect(screen.getByText("Overdue")).toBeTruthy()
  })
  it("says so when the login has no client, and signs out", async () => {
    usePortalAuthStore.setState({ token: "t", user: { portalUserId: "u1", email: "c@x.com", fullName: "N" } })
    api.clients.mockResolvedValue([])
    at("/compliance-services/portal", <CsPortalHomePage />)
    expect(await screen.findByText(/not linked to a client yet/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "N" }))
    fireEvent.click(screen.getByRole("button", { name: "Sign out" }))
    await waitFor(() => expect(screen.getByText("login screen")).toBeTruthy())
    expect(usePortalAuthStore.getState().token).toBeNull()
  })
})
