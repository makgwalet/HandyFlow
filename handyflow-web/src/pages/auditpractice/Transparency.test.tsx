// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { TransparencySection } from "./TransparencyReport"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
const perm = vi.hoisted(() => ({ manage: true }))
vi.mock("../../api/client", () => ({ apiClient: api }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perm.manage && p === "AUDITPRACTICE_MANAGE" }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/transparency"
const rep = (o: any = {}) => ({ id: "t1", version: 1, periodLabel: "FY2026", body: "Firm wording", status: "DRAFT", publishedOn: null, figures: null, ...o })
const figures = { capturedOn: "2026-12-10", engagementsByStatus: { FIELDWORK: 2, COMPLETED: 1 }, reportsIssued: 1, engagementsWithQualityReviewSignedOff: 1, quality: { activeRisks: 5, activeResponses: 8, deficienciesNotClosed: 3, deficienciesClosed: 4 } }

describe("TransparencySection", () => {
  beforeEach(() => { Object.values(api).forEach(m => m.mockReset()); perm.manage = true })
  afterEach(() => cleanup())

  it("saves the firm's wording with its period", async () => {
    api.get.mockImplementation(() => ok([]))
    api.post.mockResolvedValue({ data: { data: [] } })
    wrap(<TransparencySection />)
    await screen.findByText("No transparency report yet.")
    expect((screen.getByText("Save as draft") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Period covered"), { target: { value: "FY2026" } })
    fireEvent.change(screen.getByLabelText("Transparency report text"), { target: { value: "Our report" } })
    fireEvent.click(screen.getByText("Save as draft"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(B, { periodLabel: "FY2026", body: "Our report" }))
  })

  it("approves a draft, and shows the figures captured with an approved one", async () => {
    api.get.mockImplementation(() => ok([rep()]))
    api.post.mockResolvedValue({ data: { data: [] } })
    wrap(<TransparencySection />)
    fireEvent.click(await screen.findByText("Approve version 1"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/t1/approve`, {}))
    cleanup()
    api.get.mockImplementation(() => ok([rep({ status: "APPROVED", figures })]))
    wrap(<TransparencySection />)
    await screen.findByText(/Figures captured 2026-12-10/)
    expect(screen.getByText(/1 reports issued/)).toBeTruthy()
    expect(screen.queryByText("Edit version 1")).toBeNull()
  })

  it("publishes with a date and withdraws only with a reason", async () => {
    api.get.mockImplementation(() => ok([rep({ status: "APPROVED", figures })]))
    api.post.mockResolvedValue({ data: { data: [] } })
    wrap(<TransparencySection />)
    fireEvent.click(await screen.findByText("Withdraw approval of version 1"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Figures changed" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/t1/withdraw`, { reason: "Figures changed" }))
    fireEvent.click(await screen.findByText("Publish version 1"))
    fireEvent.change(screen.getByLabelText("Date published"), { target: { value: "2026-12-10" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/t1/publish`, { publishedOn: "2026-12-10" }))
  })

  it("is read-only without manage rights", async () => {
    perm.manage = false
    api.get.mockImplementation(() => ok([rep()]))
    wrap(<TransparencySection />)
    await screen.findByText("Firm wording")
    expect(screen.queryByText("Approve version 1")).toBeNull()
    expect(screen.queryByLabelText("Period covered")).toBeNull()
  })
})
