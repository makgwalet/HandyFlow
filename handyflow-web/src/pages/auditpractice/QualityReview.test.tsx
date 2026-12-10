// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { QualityReviewSection } from "./EngagementQualityReview"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1/quality-review"
const pt = (o: any = {}) => ({ id: "p1", ref: "EQR-01", point: "Revenue judgement", status: "OPEN", response: null, ...o })
const ov = (o: any = {}) => ({ hasReviewer: true, isReviewer: false, points: [], signoff: null, ...o })

describe("QualityReviewSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("says when no quality reviewer is on the team", async () => {
    api.get.mockImplementation(() => ok(ov({ hasReviewer: false })))
    wrap(<QualityReviewSection id="e1" status="REVIEW" manage />)
    await screen.findByText(/No quality reviewer is on the engagement team/)
  })

  it("lets the reviewer raise a point but not a team member", async () => {
    api.get.mockImplementation(() => ok(ov({ isReviewer: true })))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<QualityReviewSection id="e1" status="REVIEW" manage />)
    fireEvent.change(await screen.findByLabelText("New point"), { target: { value: "Check cut-off" } })
    fireEvent.click(screen.getByText("Raise point"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/points`, { text: "Check cut-off" }))
    cleanup()
    api.get.mockImplementation(() => ok(ov()))
    wrap(<QualityReviewSection id="e1" status="REVIEW" manage />)
    await screen.findByText("No points raised.")
    expect(screen.queryByLabelText("New point")).toBeNull()
  })

  it("lets the team answer an open point", async () => {
    api.get.mockImplementation(() => ok(ov({ points: [pt()] })))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<QualityReviewSection id="e1" status="REVIEW" manage />)
    fireEvent.click(await screen.findByText("Answer EQR-01"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Response"), { target: { value: "Re-performed" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/points/p1/answer`, { text: "Re-performed" }))
  })

  it("holds sign-off until every point is cleared and a scope is written", async () => {
    api.get.mockImplementation(() => ok(ov({ isReviewer: true, points: [pt({ status: "ANSWERED", response: "Done" })] })))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<QualityReviewSection id="e1" status="REVIEW" manage />)
    await screen.findByText(/1 point is not cleared yet/)
    fireEvent.change(screen.getByLabelText("What was reviewed"), { target: { value: "Planning and file" } })
    expect((screen.getByText("Sign off review") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.click(screen.getByText("Clear EQR-01"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/points/p1/clear`, {}))
  })

  it("signs off when all is cleared, and is fixed afterwards", async () => {
    api.get.mockImplementation(() => ok(ov({ isReviewer: true, points: [pt({ status: "CLEARED", response: "Done" })] })))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<QualityReviewSection id="e1" status="REPORTING" manage />)
    fireEvent.change(await screen.findByLabelText("What was reviewed"), { target: { value: "Planning and file" } })
    fireEvent.click(screen.getByText("Sign off review"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/sign-off`, { text: "Planning and file" }))
    cleanup()
    api.get.mockImplementation(() => ok(ov({ isReviewer: true, points: [pt({ status: "CLEARED", response: "Done" })], signoff: { scopeNote: "Planning and file", signedAt: "2026-12-10T08:00:00Z" } })))
    wrap(<QualityReviewSection id="e1" status="REPORTING" manage />)
    await screen.findByText(/Signed off by the quality reviewer on 2026-12-10/)
    expect(screen.queryByText("Sign off review")).toBeNull()
    expect(screen.queryByLabelText("New point")).toBeNull()
  })
})
