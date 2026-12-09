// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import HandoverPanel from "./HandoverPanel"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))

const handover = (over: any = {}) => ({
  id: "h1", status: "DRAFT", agreementType: "NCA_CREDIT_AGREEMENT", preparedByName: "Thandi", createdAt: "2026-12-01T09:00:00Z",
  packageVersion: 0, prescriptionReviewed: false, ...over,
})

function mount(list: any[], canManage = true, canAdmin = false, readiness: any[] = []) {
  api.get.mockImplementation(async (url: string) => url.endsWith("/readiness") ? { data: { data: readiness } } : { data: { data: list } })
  api.post.mockResolvedValue({ data: { data: { done: true, findings: [] } } })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <HandoverPanel caseId="c1" canManage={canManage} canAdmin={canAdmin} />
  </QueryClientProvider>)
}

describe("HandoverPanel", () => {
  beforeEach(() => vi.clearAllMocks())
  afterEach(() => cleanup())

  it("shows an empty message and offers to start", async () => {
    mount([])
    expect(await screen.findByText(/No handover to Legal Practice/)).toBeTruthy()
    expect(screen.getByText("+ Start handover")).toBeTruthy()
  })

  it("does not offer a second handover while one is open", async () => {
    mount([handover()])
    await screen.findByText("Draft")
    expect(screen.queryByText("+ Start handover")).toBeNull()
  })

  it("starts a draft once the agreement type is chosen", async () => {
    mount([])
    fireEvent.click(await screen.findByText("+ Start handover"))
    expect((screen.getByText("Save draft") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Agreement type"), { target: { value: "OTHER_COMMERCIAL" } })
    fireEvent.click(screen.getByText("Save draft"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/cases/c1/legal-handovers",
      { agreementType: "OTHER_COMMERCIAL", creditorAuthorityNote: null, notes: null, evidenceIds: [] }))
  })

  it("shows readiness findings, blocking ones first called out", async () => {
    mount([handover()], true, false, [{ code: "A", severity: "BLOCKING", message: "No demand recorded" }, { code: "B", severity: "WARNING", message: "Open promise to pay" }])
    fireEvent.click(await screen.findByText("Check readiness"))
    expect(await screen.findByText(/1 blocking, 1 warning/)).toBeTruthy()
    expect(screen.getByText(/Must fix: No demand recorded/)).toBeTruthy()
  })

  it("explains a submit that a blocking finding stopped", async () => {
    mount([handover()])
    api.post.mockResolvedValue({ data: { data: { done: false, findings: [{ code: "A", severity: "BLOCKING", message: "Prescription not reviewed" }] } } })
    fireEvent.click(await screen.findByText("Submit for review"))
    expect(await screen.findByText(/Not done yet/)).toBeTruthy()
    expect(screen.getByText(/Must fix: Prescription not reviewed/)).toBeTruthy()
  })

  it("shows supervisor buttons only to admins", async () => {
    mount([handover({ status: "IN_REVIEW" })], true, false)
    await screen.findByText("In review")
    expect(screen.queryByText("Approve")).toBeNull()
    cleanup()
    mount([handover({ status: "IN_REVIEW" })], true, true)
    expect(await screen.findByText("Approve")).toBeTruthy()
  })

  it("needs a reason to return and sends it", async () => {
    mount([handover({ status: "APPROVED" })], true, true)
    fireEvent.click(await screen.findByText("Return to draft"))
    expect((screen.getByText("Confirm") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Wrong agreement type" } })
    fireEvent.click(screen.getByText("Confirm"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/legal-handovers/h1/return", { reason: "Wrong agreement type" }))
  })

  it("shows the server's message when a step fails", async () => {
    mount([handover({ status: "IN_REVIEW" })], true, true)
    api.post.mockRejectedValue({ response: { data: { message: "Approver must differ from the preparer" } } })
    fireEvent.click(await screen.findByText("Approve"))
    expect(await screen.findByText("Approver must differ from the preparer")).toBeTruthy()
  })
})
