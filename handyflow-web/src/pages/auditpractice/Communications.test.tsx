// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { CommunicationSection } from "./EngagementCommunications"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1/communications"
const pt = (o: any = {}) => ({ id: "p1", seq: 1, category: "CONTROL_DEFICIENCY", severity: "HIGH", matter: "No segregation of duties", recommendation: null, status: "OPEN", events: [], ...o })
const cm = (o: any = {}) => ({ id: "c1", reference: "COM-0001", kind: "MANAGEMENT_LETTER", title: "FY26 letter", addressee: "Finance director", summary: null, status: "DRAFT", issuedOn: null, pointsOpen: 1, points: [pt()], ...o })

describe("CommunicationSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("starts a draft", async () => {
    api.get.mockImplementation(() => ok([]))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<CommunicationSection id="e1" manage />)
    await screen.findByText("None recorded on this engagement.")
    expect((screen.getByText("Start draft") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Communication title"), { target: { value: "FY26 letter" } })
    fireEvent.change(screen.getByLabelText("Addressed to"), { target: { value: "Finance director" } })
    fireEvent.click(screen.getByText("Start draft"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(B, { kind: "MANAGEMENT_LETTER", title: "FY26 letter", addressee: "Finance director", summary: null }))
  })

  it("adds a point to a draft and issues it with a date", async () => {
    api.get.mockImplementation(() => ok([cm()]))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<CommunicationSection id="e1" manage />)
    await screen.findByText(/COM-0001/)
    fireEvent.click(screen.getByText("Add point"))
    fireEvent.change(screen.getByLabelText("The point"), { target: { value: "Bank reconciliations late" } })
    fireEvent.click(screen.getByText("Save point"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/c1/points`, { category: "CONTROL_DEFICIENCY", severity: "MEDIUM", matter: "Bank reconciliations late", recommendation: null }))
    fireEvent.click(screen.getByText("Issue"))
    fireEvent.change(screen.getByLabelText("Date issued"), { target: { value: "2026-12-09" } })
    fireEvent.click(screen.getByText("Confirm issue"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/c1/issue`, { issuedOn: "2026-12-09" }))
  })

  it("offers only responses, not editing, once issued, and records a response", async () => {
    api.get.mockImplementation(() => ok([cm({ status: "ISSUED", issuedOn: "2026-12-09" })]))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<CommunicationSection id="e1" manage />)
    await screen.findByText(/issued 2026-12-09 · 1 point not resolved/)
    expect(screen.queryByText("Add point")).toBeNull()
    expect(screen.queryByText("Remove point")).toBeNull()
    expect(screen.queryByText("Delete draft")).toBeNull()
    fireEvent.click(screen.getByText("Record response"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Date"), { target: { value: "2026-12-10" } })
    fireEvent.change(screen.getByLabelText("Management's response"), { target: { value: "Agreed, fixed by March" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/c1/points/p1/response`, { onDate: "2026-12-10", note: "Agreed, fixed by March" }))
  })

  it("lets a resolved point be reopened, and shows the dated entries", async () => {
    api.get.mockImplementation(() => ok([cm({ status: "ISSUED", issuedOn: "2026-12-09", pointsOpen: 0, points: [pt({ status: "RESOLVED", events: [{ action: "RESPONSE", onDate: "2026-12-10", note: "Agreed", at: "x", byName: "Thandi Nkosi" }, { action: "RESOLVED", onDate: "2026-12-11", note: "Done", at: "y" }] })] })]))
    wrap(<CommunicationSection id="e1" manage />)
    await screen.findByText(/Resolved · by unknown user: Done/)
    expect(screen.getByText(/Response · by Thandi Nkosi: Agreed/)).toBeTruthy()
    expect(screen.getByText("Reopen")).toBeTruthy()
    expect(screen.queryByText("Mark resolved")).toBeNull()
  })

  it("shows no buttons without the manage permission and shows server refusals", async () => {
    api.get.mockImplementation(() => ok([cm()]))
    const { unmount } = wrap(<CommunicationSection id="e1" manage={false} />)
    await screen.findByText(/COM-0001/)
    expect(screen.queryByText("Issue")).toBeNull()
    expect(screen.queryByText("Start draft")).toBeNull()
    unmount(); cleanup()
    api.post.mockRejectedValue({ response: { data: { message: "Only a partner or manager on the engagement team can issue this" } } })
    wrap(<CommunicationSection id="e1" manage />)
    await screen.findByText(/COM-0001/)
    fireEvent.click(screen.getByText("Issue"))
    fireEvent.click(screen.getByText("Confirm issue"))
    await screen.findByText(/Only a partner or manager/)
  })
  it("edits a draft's title, addressee and summary", async () => {
    api.get.mockImplementation(() => ok([cm({ summary: "Old" })]))
    api.put.mockResolvedValue({ data: { data: {} } })
    wrap(<CommunicationSection id="e1" manage />)
    fireEvent.click(await screen.findByText("Edit draft"))
    expect((screen.getByLabelText("Draft title") as HTMLInputElement).value).toBe("FY26 letter")
    expect((screen.getByLabelText("Draft summary") as HTMLInputElement).value).toBe("Old")
    fireEvent.change(screen.getByLabelText("Draft title"), { target: { value: " " } })
    expect((screen.getByText("Save changes") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Draft title"), { target: { value: "FY26 management letter" } })
    fireEvent.change(screen.getByLabelText("Draft summary"), { target: { value: "" } })
    fireEvent.click(screen.getByText("Save changes"))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith(`${B}/c1`, { title: "FY26 management letter", addressee: "Finance director", summary: null }))
  })

  it("offers no edit once a letter is issued, or to someone who cannot manage", async () => {
    api.get.mockImplementation(() => ok([cm({ status: "ISSUED", issuedOn: "2026-12-09" })]))
    wrap(<CommunicationSection id="e1" manage />)
    await screen.findByText(/COM-0001/)
    expect(screen.queryByText("Edit draft")).toBeNull()
    cleanup()
    api.get.mockImplementation(() => ok([cm()]))
    wrap(<CommunicationSection id="e1" manage={false} />)
    await screen.findByText(/COM-0001/)
    expect(screen.queryByText("Edit draft")).toBeNull()
  })
})
