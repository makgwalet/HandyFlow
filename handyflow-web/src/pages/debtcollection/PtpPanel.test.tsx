// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import PtpPanel from "./PtpPanel"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))

const ptp = (over: any = {}) => ({
  id: "p1", status: "ACTIVE", amount: 500, dueDate: "2026-12-20", graceEnd: "2026-12-22", frequency: "ONE_OFF",
  amountReceived: 100, shortfall: 400, terms: "Pays after salary", createdByName: "Thandi", ...over,
})

function mount(list: any[], canManage = true) {
  api.get.mockResolvedValue({ data: { data: list } })
  api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <PtpPanel caseId="c1" canManage={canManage} />
  </QueryClientProvider>)
}

describe("PtpPanel", () => {
  beforeEach(() => vi.clearAllMocks())
  afterEach(() => cleanup())

  it("lists promises with received and short amounts", async () => {
    mount([ptp()])
    expect(await screen.findByText(/Promises to pay \(1 open\)/)).toBeTruthy()
    expect(screen.getByText("Pays after salary")).toBeTruthy()
    expect(screen.getByText(/short R/)).toBeTruthy()
  })

  it("hides actions without manage permission", async () => {
    mount([ptp()], false)
    await screen.findByText("Pays after salary")
    expect(screen.queryByText("+ Record promise")).toBeNull()
    expect(screen.queryByText("Record payment")).toBeNull()
  })

  it("records a promise once the form is complete", async () => {
    mount([])
    fireEvent.click(await screen.findByText("+ Record promise"))
    expect((screen.getByText("Save promise") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Amount promised"), { target: { value: "750" } })
    fireEvent.change(screen.getByLabelText("Promised date"), { target: { value: "2099-01-15" } })
    fireEvent.change(screen.getByLabelText("How promised"), { target: { value: "PHONE_CALL" } })
    fireEvent.click(screen.getByText("Save promise"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/cases/c1/ptps",
      expect.objectContaining({ amount: 750, dueDate: "2099-01-15", source: "PHONE_CALL", frequency: "ONE_OFF", additionalOccurrences: 0, graceDays: 2, accepted: true })))
  })

  it("offers Debtor confirmed only for a proposed promise", async () => {
    mount([ptp({ status: "PROPOSED" })])
    fireEvent.click(await screen.findByText("Debtor confirmed"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/ptps/p1/accept"))
    expect(screen.queryByText("Record payment")).toBeNull()
  })

  it("records a payment and needs a reason to cancel", async () => {
    mount([ptp()])
    fireEvent.click(await screen.findByText("Record payment"))
    fireEvent.change(screen.getByLabelText("Amount received"), { target: { value: "200" } })
    fireEvent.click(screen.getByText("Save payment"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/ptps/p1/receipts", { amount: 200, reference: null }))
    fireEvent.click(await screen.findByText("Cancel promise"))
    expect((screen.getByText("Confirm cancel") as HTMLButtonElement).disabled).toBe(true)
  })

  it("shows the server's message when a save fails", async () => {
    mount([ptp()])
    api.post.mockRejectedValue({ response: { data: { message: "Promise already resolved" } } })
    fireEvent.click(await screen.findByText("Re-check payment"))
    expect(await screen.findByText("Promise already resolved")).toBeTruthy()
  })
})
