// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { ChecklistSection } from "./EngagementChecklists"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1/checklists"
const item = (o: any = {}) => ({ id: "i1", ref: "GC-01", listKind: "GOING_CONCERN", text: "Obtain the forecast", itemDate: null, status: "OPEN", note: null, ...o })

describe("ChecklistSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("adds a firm-written item to the chosen list", async () => {
    api.get.mockImplementation(() => ok([]))
    api.post.mockResolvedValue({ data: { data: [] } })
    wrap(<ChecklistSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/The firm writes its own/)
    expect((screen.getByText("Add item") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("List"), { target: { value: "SUBSEQUENT_EVENTS" } })
    fireEvent.change(screen.getByLabelText("Item"), { target: { value: "Read minutes after year end" } })
    fireEvent.click(screen.getByText("Add item"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(B, { listKind: "SUBSEQUENT_EVENTS", text: "Read minutes after year end", itemDate: null }))
  })

  it("answers an item only with a note, and counts what is open", async () => {
    api.get.mockImplementation(() => ok([item(), item({ id: "i2", ref: "GC-02", status: "DONE", note: "Done" })]))
    api.post.mockResolvedValue({ data: { data: [] } })
    wrap(<ChecklistSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/1 of 2 still open/)
    fireEvent.click(screen.getByText("Answer GC-01"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Outcome"), { target: { value: "NOT_NEEDED" } })
    fireEvent.change(screen.getByLabelText("Note"), { target: { value: "No borrowings" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/i1/resolve`, { status: "NOT_NEEDED", note: "No borrowings" }))
  })

  it("reopens only with a reason", async () => {
    api.get.mockImplementation(() => ok([item({ status: "DONE", note: "Done" })]))
    api.post.mockResolvedValue({ data: { data: [] } })
    wrap(<ChecklistSection id="e1" status="REVIEW" manage />)
    fireEvent.click(await screen.findByText("Reopen GC-01"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason for reopening"), { target: { value: "New facts" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/i1/reopen`, { reason: "New facts" }))
  })

  it("has no controls on a closed engagement and draws no conclusion", async () => {
    api.get.mockImplementation(() => ok([item()]))
    wrap(<ChecklistSection id="e1" status="CLOSED" manage />)
    await screen.findByText("Obtain the forecast")
    expect(screen.queryByText("Answer GC-01")).toBeNull()
    expect(screen.queryByText("Add item")).toBeNull()
    expect(screen.getByText("History of GC-01")).toBeTruthy()
  })
})
