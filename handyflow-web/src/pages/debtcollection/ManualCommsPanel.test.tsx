// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import ManualCommsPanel from "./ManualCommsPanel"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))

const letterRow = { kind: "COMMUNICATION", at: "2026-12-01", channel: "LETTER", direction: "OUTBOUND", summary: "Final demand", status: "SENT", refId: "m1" }
function mount(rows: any[] = [], canManage = true) {
  api.get.mockResolvedValue({ data: { data: rows } }); api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ManualCommsPanel caseId="c1" canManage={canManage} /></QueryClientProvider>)
}

describe("ManualCommsPanel", () => {
  beforeEach(() => { api.get.mockReset(); api.post.mockReset() })
  afterEach(() => cleanup())

  it("shows nothing and loads nothing without manage access", () => { mount([], false); expect(screen.queryByText("+ Record a reply")).toBeNull(); expect(api.get).not.toHaveBeenCalled() })
  it("records a reply only when complete", async () => {
    mount()
    fireEvent.click(screen.getByText("+ Record a reply"))
    const save = screen.getByRole("button", { name: "Save reply" }) as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reply from"), { target: { value: "0821234567" } })
    fireEvent.change(screen.getByLabelText("What the debtor said"), { target: { value: "STOP" } })
    fireEvent.click(save)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/cases/c1/communications/inbound", { channel: "SMS", from: "0821234567", body: "STOP" }))
    expect(await screen.findByText(/Reply recorded/)).toBeTruthy()
  })
  it("records a posted letter", async () => {
    mount()
    fireEvent.click(screen.getByText("+ Record a posted letter"))
    fireEvent.change(screen.getByLabelText("Postal address"), { target: { value: "1 Main Rd" } })
    fireEvent.change(screen.getByLabelText("Letter subject"), { target: { value: "Final demand" } })
    fireEvent.click(screen.getByRole("button", { name: "Save letter" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/cases/c1/communications/letters", { purpose: "DEMAND", postalAddress: "1 Main Rd", subject: "Final demand", summary: null, dispatchMethod: "REGISTERED_POST", trackingReference: null }))
  })
  it("marks a waiting letter delivered or returned", async () => {
    mount([letterRow])
    expect(await screen.findByText("Final demand")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Returned" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/communications/m1/delivery-status", { status: "RETURNED" }))
  })
  it("shows the server's message when saving fails", async () => {
    mount(); api.post.mockRejectedValueOnce({ response: { data: { message: "Case is closed" } } })
    fireEvent.click(screen.getByText("+ Record a reply"))
    fireEvent.change(screen.getByLabelText("Reply from"), { target: { value: "a@b.co" } })
    fireEvent.change(screen.getByLabelText("What the debtor said"), { target: { value: "hello" } })
    fireEvent.click(screen.getByRole("button", { name: "Save reply" }))
    expect(await screen.findByText("Case is closed")).toBeTruthy()
  })
})
