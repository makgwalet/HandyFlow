// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { ReportSection } from "./EngagementReport"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1/reports"
const rep = (o: any = {}) => ({ id: "r1", version: 1, body: "Firm wording", status: "DRAFT", reportDate: null, issuedOn: null, ...o })
const ov = (reports: any[], r: any = {}) => ({ reports, readiness: { workpapersNotLocked: 3, reviewNotesNotCleared: 2, misstatementsUnresolved: 1, misstatementsUncorrected: 4, checklistItemsOpen: 5, qualityPointsNotCleared: 0, qualityReviewSignedOff: true, representationStatus: "RECEIVED", ...r } })

describe("ReportSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("shows plain counts that do not block, and saves the firm's wording", async () => {
    api.get.mockImplementation(() => ok(ov([])))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<ReportSection id="e1" status="REPORTING" manage />)
    await screen.findByText(/3 workpapers not locked/)
    expect(screen.getByText(/quality review signed off/)).toBeTruthy()
    expect(screen.getByText(/representation letter: signed by management/)).toBeTruthy()
    expect(screen.getByText(/do not block the report/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Report text"), { target: { value: "Our report" } })
    fireEvent.click(screen.getByText("Save as draft"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(B, { body: "Our report" }))
  })

  it("approves with a report date", async () => {
    api.get.mockImplementation(() => ok(ov([rep()])))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<ReportSection id="e1" status="REPORTING" manage />)
    fireEvent.click(await screen.findByText("Approve version 1"))
    fireEvent.change(screen.getByLabelText("Date of the report"), { target: { value: "2026-12-09" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/r1/approve`, { reportDate: "2026-12-09" }))
  })

  it("withdraws an approval only with a reason, and issues with a date", async () => {
    api.get.mockImplementation(() => ok(ov([rep({ status: "APPROVED", reportDate: "2026-12-09" })])))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<ReportSection id="e1" status="REPORTING" manage />)
    fireEvent.click(await screen.findByText("Withdraw approval of version 1"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Late adjustment" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/r1/withdraw`, { reason: "Late adjustment" }))
    fireEvent.click(await screen.findByText("Issue version 1"))
    fireEvent.change(screen.getByLabelText("Date issued"), { target: { value: "2026-12-10" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/r1/issue`, { issuedOn: "2026-12-10" }))
  })

  it("has no controls on an issued report or a closed engagement", async () => {
    api.get.mockImplementation(() => ok(ov([rep({ status: "ISSUED", reportDate: "2026-12-09", issuedOn: "2026-12-10" })])))
    wrap(<ReportSection id="e1" status="REPORTING" manage />)
    await screen.findByText(/issued 2026-12-10/)
    expect(screen.queryByText("Edit version 1")).toBeNull()
    expect(screen.queryByText("Issue version 1")).toBeNull()
    cleanup()
    api.get.mockImplementation(() => ok(ov([rep()])))
    wrap(<ReportSection id="e1" status="COMPLETED" manage />)
    await screen.findByText("Firm wording")
    expect(screen.queryByText("Approve version 1")).toBeNull()
  })
})
