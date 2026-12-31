// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"

vi.mock("../../api/auditorPortal.api", () => ({ auditorPortalApi: { getMyTenants: vi.fn(), getControlExceptions: vi.fn(), getEvidence: vi.fn(), getSharedFindings: vi.fn() } }))
vi.mock("../../components/evidenceRequests/EvidenceRequests", () => ({ EvidenceRequests: () => <div>requests</div> }))
vi.mock("../../components/auditQueries/AuditQueries", () => ({ AuditQueries: () => <div>queries</div> }))
vi.mock("../../api/evidenceRequests.api", () => ({ auditorEvidenceRequestApi: () => ({}) }))
vi.mock("../../api/auditQueries.api", () => ({ auditorAuditQueryApi: () => ({}) }))
import { auditorPortalApi } from "../../api/auditorPortal.api"
import { usePortalAuthStore } from "../../store/portalAuth.store"
import { AuditorPortalHomePage } from "./AuditorPortalHomePage"
import { AuditorPortalTenantDetailPage } from "./AuditorPortalTenantDetailPage"

const m = auditorPortalApi as any
afterEach(cleanup)
beforeEach(() => { vi.clearAllMocks(); usePortalAuthStore.setState({ token: null, user: null }) })

const at = (ui: React.ReactElement, path = "/") => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={[path]}><Routes><Route path="/" element={ui} /><Route path="/auditor/portal" element={<div>portal home</div>} /><Route path="/auditor/portal/tenants/:tenantId" element={ui} /></Routes></MemoryRouter></QueryClientProvider>)

describe("Auditor portal", () => {
  it("a load failure on the home page is shown, not mistaken for having no access", async () => {
    m.getMyTenants.mockRejectedValue({ response: { data: { message: "Service unavailable" } } })
    at(<AuditorPortalHomePage />)
    expect((await screen.findByRole("alert")).textContent).toContain("Service unavailable")
    expect(screen.queryByText("No business gave you access yet")).toBeNull()
  })

  it("no access is shown as no access", async () => {
    m.getMyTenants.mockResolvedValue([])
    at(<AuditorPortalHomePage />)
    expect(await screen.findByText("No business gave you access yet")).toBeTruthy()
  })

  it("a load failure on a business is shown, not mistaken for empty records", async () => {
    m.getControlExceptions.mockRejectedValue({ response: { data: { message: "Access revoked" } } })
    m.getEvidence.mockResolvedValue([])
    at(<AuditorPortalTenantDetailPage />, "/auditor/portal/tenants/abcdef123456")
    expect((await screen.findByRole("alert")).textContent).toBe("Access revoked")
    expect(screen.queryByText("No control exceptions on record.")).toBeNull()
  })

  it("the sections switch, and say which one is open", async () => {
    m.getControlExceptions.mockResolvedValue([])
    m.getEvidence.mockResolvedValue([])
    at(<AuditorPortalTenantDetailPage />, "/auditor/portal/tenants/abcdef123456")
    expect(await screen.findByText("No control exceptions on record.")).toBeTruthy()
    expect(screen.getByRole("button", { name: "Control exceptions" }).getAttribute("aria-current")).toBe("page")
    fireEvent.click(screen.getByRole("button", { name: "Evidence" }))
    expect(await screen.findByText("No evidence on file.")).toBeTruthy()
    expect(screen.getByRole("button", { name: "Evidence" }).getAttribute("aria-current")).toBe("page")
  })
})

describe("Auditor portal shows shared findings", () => {
  const f = { id: "f1", title: "Late bank reconciliations", description: "Three months late", rootCause: "Staffing", recommendation: "Monthly sign-off", managementResponse: null, severity: "HIGH", status: "CLOSED", dueDate: null, closedAt: "2026-11-30T00:00:00Z", previouslyClosedAt: null, reopenedAt: null, reopenReason: null, sharedAt: "2026-12-01T00:00:00Z", sharingReason: "Auditor asked" }
  it("lists findings the business shared, on their own tab", async () => {
    m.getControlExceptions.mockResolvedValue([]); m.getEvidence.mockResolvedValue([]); m.getSharedFindings.mockResolvedValue([f])
    at(<AuditorPortalTenantDetailPage />, "/auditor/portal/tenants/abcdef123456")
    fireEvent.click(await screen.findByRole("button", { name: "Internal audit findings" }))
    expect(await screen.findByText("Late bank reconciliations")).toBeTruthy()
    expect(screen.getByText(/Recommendation: Monthly sign-off/)).toBeTruthy()
    expect(screen.getByText(/Shared because: Auditor asked/)).toBeTruthy()
  })
  it("says so when nothing is shared, and a failed findings call does not hide the rest", async () => {
    m.getControlExceptions.mockResolvedValue([]); m.getEvidence.mockResolvedValue([]); m.getSharedFindings.mockRejectedValue(new Error("x"))
    at(<AuditorPortalTenantDetailPage />, "/auditor/portal/tenants/abcdef123456")
    fireEvent.click(await screen.findByRole("button", { name: "Internal audit findings" }))
    expect(await screen.findByText("No Internal Audit findings have been shared with you.")).toBeTruthy()
  })
})

describe("Auditor portal shows business names", () => {
  it("lists each business by name, falling back to a short id", async () => {
    m.getMyTenants.mockResolvedValue([{ tenantId: "aaaaaaaa-1", acceptedAt: "2026-09-01T00:00:00Z", businessName: "Zeta Earthmoving" }, { tenantId: "bbbbbbbb-2", acceptedAt: "2026-09-01T00:00:00Z", businessName: null }])
    at(<AuditorPortalHomePage />)
    expect(await screen.findByText("Zeta Earthmoving")).toBeTruthy()
    expect(screen.getByText("Business bbbbbbbb")).toBeTruthy()
  })

  it("shows the business name on its review page", async () => {
    m.getControlExceptions.mockResolvedValue([]); m.getEvidence.mockResolvedValue([])
    m.getMyTenants.mockResolvedValue([{ tenantId: "abcdef123456", acceptedAt: "2026-09-01T00:00:00Z", businessName: "Zeta Earthmoving" }])
    at(<AuditorPortalTenantDetailPage />, "/auditor/portal/tenants/abcdef123456")
    expect(await screen.findByText("Zeta Earthmoving")).toBeTruthy()
  })
})
