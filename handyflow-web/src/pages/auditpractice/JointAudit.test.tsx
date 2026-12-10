// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { JointAuditSection } from "./EngagementJointAudit"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const J = "/api/v1/audit-practice/engagements/e1/joint-audit"
const own = { id: "f1", name: "Smit & Co", own: true, partner: null, independenceOn: null, qualityCheckedOn: null, qualityNote: null }
const other = { id: "f2", name: "Naidoo Inc", own: false, partner: null, independenceOn: "2026-12-01", qualityCheckedOn: "2026-12-02", qualityNote: null }
const ov = (o: any = {}) => ({ joint: true, arrangement: { agreementOn: null, agreementRef: null, disputeProcess: null, archiveConfirmedOn: null }, firms: [own, other], allocations: [], crossReviews: [], differences: [], openPoints: ["Record the joint auditors' agreement, if there is one, and where it is kept"], ...o })

describe("JointAuditSection", () => {
  beforeEach(() => { Object.values(api).forEach(m => m.mockReset()); api.post.mockResolvedValue({ data: {} }); api.put.mockResolvedValue({ data: {} }); api.delete.mockResolvedValue({ data: {} }) })
  afterEach(cleanup)

  it("shows nothing for a normal engagement when the user cannot manage", async () => {
    api.get.mockImplementation(() => ok({ joint: false, arrangement: null, firms: [], allocations: [], crossReviews: [], differences: [], openPoints: [] }))
    const { container } = wrap(<JointAuditSection id="e1" status="FIELDWORK" manage={false} />)
    await waitFor(() => expect(api.get).toHaveBeenCalled())
    expect(container.textContent).toBe("")
  })

  it("records an engagement as a joint audit", async () => {
    api.get.mockImplementation(() => ok({ joint: false, arrangement: null, firms: [], allocations: [], crossReviews: [], differences: [], openPoints: [] }))
    wrap(<JointAuditSection id="e1" status="PLANNING" manage />)
    fireEvent.click(await screen.findByRole("button", { name: "Record this as a joint audit" }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith(J, { agreementOn: null, agreementRef: null, disputeProcess: null, archiveConfirmedOn: null }))
  })

  it("lists what is still to record and says it does not show compliance", async () => {
    api.get.mockImplementation(() => ok(ov()))
    wrap(<JointAuditSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/Still to record or check/)
    expect(screen.getByText(/where it is kept/)).toBeTruthy()
    expect(screen.getByText(/does not show that the engagement complies/)).toBeTruthy()
  })

  it("adds a firm, an area of work and a cross-review", async () => {
    api.get.mockImplementation(() => ok(ov()))
    wrap(<JointAuditSection id="e1" status="FIELDWORK" manage />)
    fireEvent.change(await screen.findByLabelText("Firm name"), { target: { value: "Dlamini LLP" } })
    fireEvent.click(screen.getByText("Add firm"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${J}/firms`, expect.objectContaining({ name: "Dlamini LLP", own: false })))
    fireEvent.change(screen.getByLabelText("Area of work"), { target: { value: "Retail branches" } })
    fireEvent.change(screen.getByLabelText("Performed by"), { target: { value: "f2" } })
    fireEvent.click(screen.getByText("Add area"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${J}/allocations`, expect.objectContaining({ area: "Retail branches", firmId: "f2", basis: "BUSINESS_UNIT" })))
    const add = screen.getByText("Add cross-review") as HTMLButtonElement
    expect(add.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Whose work was reviewed"), { target: { value: "f1" } })
    fireEvent.change(screen.getByLabelText("What was reviewed"), { target: { value: "Planning WPs" } })
    fireEvent.change(screen.getByLabelText("Reviewer"), { target: { value: "Thandi" } })
    fireEvent.change(screen.getByLabelText("Review date"), { target: { value: "2026-12-09" } })
    fireEvent.click(add)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${J}/cross-reviews`, { stage: "PLANNING", firmId: "f1", method: "WORKING_PAPER_REVIEW", itemsReviewed: "Planning WPs", reviewer: "Thandi", reviewedOn: "2026-12-09" }))
  })

  it("closes a difference only with an outcome and a date, and hides controls when closed to changes", async () => {
    api.get.mockImplementation(() => ok(ov({ differences: [{ id: "d1", topic: "Revenue cut-off", detail: null, raisedOn: "2026-12-05", status: "OPEN", resolution: null, resolvedOn: null }] })))
    wrap(<JointAuditSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByRole("button", { name: "Close Revenue cut-off" }))
    const go = screen.getByRole("button", { name: "Confirm: close" }) as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("How it ended"), { target: { value: "Extra testing" } })
    fireEvent.change(screen.getByLabelText("Closed on"), { target: { value: "2026-12-08" } })
    fireEvent.click(go)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${J}/differences/d1/close`, { status: "RESOLVED", resolution: "Extra testing", resolvedOn: "2026-12-08" }))
    cleanup()
    wrap(<JointAuditSection id="e1" status="COMPLETED" manage />)
    await screen.findByText("Revenue cut-off")
    expect(screen.queryByRole("button", { name: /Close Revenue/ })).toBeNull()
    expect(screen.queryByText("Add firm")).toBeNull()
  })
})
