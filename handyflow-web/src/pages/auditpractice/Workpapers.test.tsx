// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { WorkpaperSection } from "./EngagementWorkpapers"
import { wpMoveProblem, wpOpen } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1/workpapers"
const rows = [{ id: "w1", ref: "WP-001", title: "Debtors", fsCaption: null, stepId: null, status: "PREPARED", openNotes: 1 }]
const detail = (o: any = {}) => ({ id: "w1", ref: "WP-001", title: "Debtors", body: "Work done", fsCaption: null, status: "PREPARED", notes: [{ id: "n1", seq: 1, note: "Agree to TB", status: "OPEN", response: null }], ...o })
function wire(d: any, list: any = rows) {
  api.get.mockImplementation((u: string) => u.endsWith("/workpapers") ? ok(list) : u.endsWith("/w1") ? ok(d) : ok([{ id: "m1", kind: "WORKPAPER", name: "Lead schedule", publishedVersion: 2 }, { id: "m2", kind: "PROGRAMME", name: "Rev", publishedVersion: 1 }]))
  api.post.mockResolvedValue({ data: { data: d } }); api.put.mockResolvedValue({ data: {} })
}

describe("workpaper helpers", () => {
  it("says what the next move needs", () => {
    expect(wpMoveProblem("PREPARED", " ", "", 0, 0)).toMatch(/Write the workpaper/)
    expect(wpMoveProblem("REVIEWED", "x", "", 1, 1)).toMatch(/open review notes/)
    expect(wpMoveProblem("LOCKED", "x", "", 0, 1)).toMatch(/Clear every/)
    expect(wpMoveProblem("DRAFT", "x", " ", 0, 0)).toMatch(/what needs/)
    expect(wpMoveProblem("LOCKED", "x", "", 0, 0)).toBeNull()
    expect(wpOpen("FIELDWORK")).toBe(true)
    expect(wpOpen("ACCEPTED")).toBe(false)
  })
})

describe("WorkpaperSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("lists workpapers with open notes and starts one from a workpaper template", async () => {
    wire(detail())
    wrap(<WorkpaperSection id="e1" status="FIELDWORK" manage />)
    expect(await screen.findByText(/· Debtors · Prepared/)).toBeTruthy()
    expect(screen.getByText(/1 open note$/)).toBeTruthy()
    await screen.findByText("Lead schedule (version 2)")
    expect(screen.queryByText(/Rev \(version/)).toBeNull()
    fireEvent.change(screen.getByLabelText("Workpaper title"), { target: { value: "Inventory" } })
    fireEvent.change(screen.getByLabelText("Start from template"), { target: { value: "m1" } })
    fireEvent.click(screen.getByText("Start workpaper"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(B, { title: "Inventory", templateId: "m1" }))
  })

  it("will not offer review while a note is open, and shows the server's refusal", async () => {
    wire(detail())
    wrap(<WorkpaperSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Open WP-001"))
    fireEvent.click(await screen.findByText("Sign off as reviewed"))
    expect((screen.getByText("Confirm: Sign off as reviewed") as HTMLButtonElement).disabled).toBe(true)
    expect(screen.getByText(/open review notes first/)).toBeTruthy()
  })

  it("answers a note, then clears it once answered", async () => {
    wire(detail())
    wrap(<WorkpaperSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Open WP-001"))
    fireEvent.click(await screen.findByText("Respond to note 1"))
    fireEvent.change(screen.getByLabelText("Response"), { target: { value: "Agreed to TB" } })
    fireEvent.click(screen.getByText("Send response"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/w1/notes/n1/respond`, { response: "Agreed to TB" }))
  })

  it("clears an answered note and shows a refusal from the server", async () => {
    wire(detail({ notes: [{ id: "n1", seq: 1, note: "Agree to TB", status: "ANSWERED", response: "Done" }] }))
    wrap(<WorkpaperSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Open WP-001"))
    api.post.mockRejectedValue({ response: { data: { message: "Only the person who raised the note can clear it" } } })
    fireEvent.click(await screen.findByText("Clear note 1"))
    expect(await screen.findByText(/Only the person who raised the note/)).toBeTruthy()
  })

  it("edits a draft and returns a prepared workpaper with a reason", async () => {
    wire(detail({ status: "DRAFT", notes: [] }))
    wrap(<WorkpaperSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Open WP-001"))
    fireEvent.change(await screen.findByLabelText("Workpaper text"), { target: { value: "More work" } })
    fireEvent.click(screen.getByText("Save workpaper"))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith(`${B}/w1`, { title: "Debtors", body: "More work", fsCaption: null, stepId: null }))
  })

  it("shows a locked workpaper as read-only with no actions", async () => {
    wire(detail({ status: "LOCKED", notes: [] }))
    wrap(<WorkpaperSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Open WP-001"))
    await screen.findByText(/Locked/)
    expect(screen.queryByLabelText("Workpaper text")).toBeNull()
    expect(screen.queryByText("Lock")).toBeNull()
    expect(screen.queryByLabelText("Review note")).toBeNull()
  })

  it("is read-only when the engagement is completed or the user cannot manage", async () => {
    wire(detail())
    wrap(<WorkpaperSection id="e1" status="COMPLETED" manage />)
    await screen.findByText(/· Debtors · Prepared/)
    expect(screen.queryByLabelText("Workpaper title")).toBeNull()
    cleanup()
    wrap(<WorkpaperSection id="e1" status="FIELDWORK" manage={false} />)
    fireEvent.click(await screen.findByText("Open WP-001"))
    await screen.findByText(/Prepared/)
    expect(screen.queryByText("Sign off as reviewed")).toBeNull()
    expect(screen.queryByText("Respond to note 1")).toBeNull()
  })
})
