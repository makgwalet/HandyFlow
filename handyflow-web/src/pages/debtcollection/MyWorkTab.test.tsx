// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import MyWorkTab from "./MyWorkTab"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const perms = vi.hoisted(() => ({ manage: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: () => perms.manage, usePermission: () => perms.manage }))

const item = (over: any = {}) => ({
  id: "w1", title: "Chase broken promise", type: "BROKEN_PTP", status: "OPEN", debtorName: "Acme Ltd", caseNumber: "DC-0001",
  totalOutstanding: 1500, dueDate: "2020-01-01", band: "URGENT", effectivePriority: 80,
  priorityReasons: "Promise broken 3 days ago; balance over R1 000",
  allowedDispositions: ["CONTACT_MADE", "OTHER"], ...over,
})

function mount(items: any[], manage = true) {
  perms.manage = manage
  api.get.mockImplementation(async (url: string) =>
    url.endsWith("/my/summary") ? { data: { data: { URGENT: items.length, HIGH: 0, MEDIUM: 0, LOW: 0 } } } : { data: { data: { content: items } } })
  api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MyWorkTab /></QueryClientProvider>)
}

describe("MyWorkTab", () => {
  beforeEach(() => vi.clearAllMocks())
  afterEach(() => cleanup())

  it("shows the item with the reasons behind its rank", async () => {
    mount([item()])
    expect(await screen.findByText("Chase broken promise")).toBeTruthy()
    expect(screen.getByText(/Why this is ranked here: Promise broken 3 days ago/)).toBeTruthy()
    expect(screen.getByText(/overdue/)).toBeTruthy()
  })

  it("shows an empty message", async () => {
    mount([])
    expect(await screen.findByText(/Nothing waiting for you/)).toBeTruthy()
  })

  it("hides actions without manage permission", async () => {
    mount([item()], false)
    await screen.findByText("Chase broken promise")
    expect(screen.queryByText("Complete")).toBeNull()
  })

  it("only offers the outcomes the item allows, and sends the chosen one", async () => {
    mount([item()])
    fireEvent.click(await screen.findByText("Complete"))
    const select = screen.getByLabelText("Outcome") as HTMLSelectElement
    expect(Array.from(select.options).map(o => o.value)).toEqual(["", "CONTACT_MADE", "OTHER"])
    expect((screen.getByText("Save outcome") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(select, { target: { value: "CONTACT_MADE" } })
    fireEvent.click(screen.getByText("Save outcome"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/work-items/w1/complete", { disposition: "CONTACT_MADE", notes: null }))
  })

  it("needs a note for Other, and a future date plus reason to snooze", async () => {
    mount([item()])
    fireEvent.click(await screen.findByText("Complete"))
    fireEvent.change(screen.getByLabelText("Outcome"), { target: { value: "OTHER" } })
    expect(screen.getByText(/Add a note/)).toBeTruthy()
    fireEvent.click(screen.getByText("Cancel"))
    fireEvent.click(screen.getByText("Snooze"))
    fireEvent.change(screen.getByLabelText("Come back on"), { target: { value: "2020-01-01" } })
    expect(screen.getByText(/must be in the future/)).toBeTruthy()
  })

  it("shows the server's message when a save fails", async () => {
    mount([item()])
    api.post.mockRejectedValue({ response: { data: { message: "Item already completed" } } })
    fireEvent.click(await screen.findByText("Complete"))
    fireEvent.change(screen.getByLabelText("Outcome"), { target: { value: "CONTACT_MADE" } })
    fireEvent.click(screen.getByText("Save outcome"))
    expect(await screen.findByText("Item already completed")).toBeTruthy()
  })
})
