// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import NoticesPanel from "./NoticesPanel"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))

const notice = (over: any = {}) => ({
  id: "n1", noticeType: "SECTION_129", noticeVersion: "2", addressUsed: "1 Main Rd", dispatchMethod: "REGISTERED_POST",
  dispatchedDate: "2026-12-01", trackingReference: "RR123", deliveryStatus: "DELIVERED", deliveredDate: "2026-12-05",
  reviewStatus: "NOT_REVIEWED", advisory: { earliestIfBothConditionsMet: "2026-12-20", publicHolidaysConfigured: false, caveat: "Confirm with your attorney." }, ...over,
})

function mount(list: any[], canManage = true, canAdmin = false) {
  api.get.mockResolvedValue({ data: { data: list } })
  api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <NoticesPanel caseId="c1" canManage={canManage} canAdmin={canAdmin} />
  </QueryClientProvider>)
}

describe("NoticesPanel", () => {
  beforeEach(() => vi.clearAllMocks())
  afterEach(() => cleanup())

  it("shows a notice with its advisory dates and warnings", async () => {
    mount([notice()])
    expect(await screen.findByText(/Section 129 notice \(v2\)/)).toBeTruthy()
    expect(screen.getByText(/advisory only, not a legal ruling/)).toBeTruthy()
    expect(screen.getByText(/Public holidays are not set up/)).toBeTruthy()
    expect(screen.getByText("Confirm with your attorney.")).toBeTruthy()
  })

  it("hides actions without permission", async () => {
    mount([notice()], false, false)
    await screen.findByText(/Section 129 notice/)
    expect(screen.queryByText("+ Record notice")).toBeNull()
    expect(screen.queryByText("Record delivery")).toBeNull()
    expect(screen.queryByText("Legal review")).toBeNull()
  })

  it("records a notice once complete", async () => {
    mount([])
    fireEvent.click(await screen.findByText("+ Record notice"))
    expect((screen.getByText("Save notice") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Notice type"), { target: { value: "LETTER_OF_DEMAND" } })
    fireEvent.change(screen.getByLabelText("Template version"), { target: { value: "3" } })
    fireEvent.change(screen.getByLabelText("Address used"), { target: { value: "5 Oak St" } })
    fireEvent.click(screen.getByText("Save notice"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/cases/c1/legal-notices",
      expect.objectContaining({ noticeType: "LETTER_OF_DEMAND", noticeVersion: "3", addressUsed: "5 Oak St", dispatchMethod: null })))
  })

  it("needs a delivered date when marking delivered", async () => {
    mount([notice({ deliveryStatus: "PENDING", deliveredDate: null })])
    fireEvent.click(await screen.findByText("Record delivery"))
    fireEvent.change(screen.getByLabelText("What happened"), { target: { value: "DELIVERED" } })
    expect((screen.getByText("Save delivery") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Date delivered"), { target: { value: "2026-12-06" } })
    fireEvent.click(screen.getByText("Save delivery"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/legal-notices/n1/delivery", { status: "DELIVERED", deliveredDate: "2026-12-06", detail: null }))
  })

  it("offers legal review to admins only after delivery facts exist", async () => {
    mount([notice({ deliveryStatus: "PENDING" })], true, true)
    await screen.findByText(/Section 129 notice/)
    expect(screen.queryByText("Legal review")).toBeNull()
    cleanup()
    mount([notice()], true, true)
    fireEvent.click(await screen.findByText("Legal review"))
    fireEvent.change(screen.getByLabelText("Review decision"), { target: { value: "ACCEPTED" } })
    fireEvent.change(screen.getByLabelText("Review note"), { target: { value: "Proof of delivery seen" } })
    fireEvent.click(screen.getByText("Save review"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/legal-notices/n1/review", { outcome: "ACCEPTED", note: "Proof of delivery seen" }))
  })

  it("shows the server's message when a review is refused", async () => {
    mount([notice()], true, true)
    api.post.mockRejectedValue({ response: { data: { message: "Reviewer must differ from the recorder" } } })
    fireEvent.click(await screen.findByText("Legal review"))
    fireEvent.change(screen.getByLabelText("Review decision"), { target: { value: "REJECTED" } })
    fireEvent.change(screen.getByLabelText("Review note"), { target: { value: "No proof" } })
    fireEvent.click(screen.getByText("Save review"))
    expect(await screen.findByText("Reviewer must differ from the recorder")).toBeTruthy()
  })
})
