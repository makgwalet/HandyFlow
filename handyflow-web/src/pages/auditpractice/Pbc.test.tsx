// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { PbcSection } from "./EngagementPlanning"
import { evidenceProblem, pbcMoveProblem, pbcOpen } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1/pbc"
const ev = { id: "v1", pbcId: "i2", title: "Bank statement", description: null, source: "CLIENT", fileName: "stmt.pdf", fileRef: null, receivedOn: "2026-12-01" }
const item = (o: any = {}) => ({ id: "i1", ref: "PBC-001", title: "Debtors age analysis", description: null, fsCaption: null, requestedFrom: "Thandi", dueDate: "2026-12-01", status: "REQUESTED", overdue: true, lastNote: null, evidence: [], ...o })
const overview = { items: [item(), item({ id: "i2", ref: "PBC-002", title: "Bank statements", status: "RECEIVED", overdue: false, dueDate: null, evidence: [ev] })], otherEvidence: [{ ...ev, id: "v2", pbcId: null, title: "Count sheet", source: "FIRM", fileName: null }], open: 2, overdue: 1 }
function wire(o: any) { api.get.mockImplementation(() => ok(o)); api.post.mockResolvedValue({ data: {} }); api.delete.mockResolvedValue({ data: {} }) }

describe("request helpers", () => {
  it("needs evidence to accept and a reason to return", () => {
    expect(pbcMoveProblem("ACCEPTED", "", 0)).toMatch(/evidence/)
    expect(pbcMoveProblem("ACCEPTED", "", 1)).toBeNull()
    expect(pbcMoveProblem("RETURNED", " ", 1)).toMatch(/why/i)
    expect(pbcMoveProblem("RECEIVED", "", 0)).toBeNull()
  })
  it("needs something to find the evidence by", () => {
    expect(evidenceProblem("x", "", "", "", "2026-12-01")).toMatch(/file name/)
    expect(evidenceProblem("x", "a.pdf", "", "", "")).toMatch(/date/)
    expect(evidenceProblem("x", "", "", "Attended", "2026-12-01")).toBeNull()
    expect(pbcOpen("FIELDWORK")).toBe(true)
    expect(pbcOpen("COMPLETED")).toBe(false)
  })
})

describe("PbcSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("shows requests with their state, overdue marker and evidence", async () => {
    wire(overview)
    wrap(<PbcSection id="e1" status="FIELDWORK" manage />)
    expect(await screen.findByText(/2 open, 1 overdue/)).toBeTruthy()
    expect(screen.getByText(/Overdue/)).toBeTruthy()
    expect(screen.getByText(/Bank statement · From the client/)).toBeTruthy()
    expect(screen.getByText(/Count sheet · Obtained by the firm/)).toBeTruthy()
  })

  it("adds a request", async () => {
    wire({ items: [], otherEvidence: [], open: 0, overdue: 0 })
    wrap(<PbcSection id="e1" status="PLANNING" manage />)
    await screen.findByText("No requests yet.")
    fireEvent.change(screen.getByLabelText("Request"), { target: { value: "Trial balance" } })
    fireEvent.change(screen.getByLabelText("Due date"), { target: { value: "2026-12-20" } })
    fireEvent.click(screen.getByText("Add request"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/items`, { title: "Trial balance", requestedFrom: null, dueDate: "2026-12-20" }))
  })

  it("returns a received request only with a reason", async () => {
    wire(overview)
    wrap(<PbcSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Return PBC-002"))
    expect((screen.getByText("Confirm: Return") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Note"), { target: { value: "Wrong period" } })
    fireEvent.click(screen.getByText("Confirm: Return"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/items/i2/status`, { status: "RETURNED", note: "Wrong period" }))
  })

  it("records evidence for a request", async () => {
    wire(overview)
    wrap(<PbcSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Record evidence for PBC-001"))
    fireEvent.change(screen.getByLabelText("Evidence title"), { target: { value: "Age analysis" } })
    fireEvent.change(screen.getByLabelText("File name"), { target: { value: "age.xlsx" } })
    fireEvent.change(screen.getByLabelText("Date received"), { target: { value: "2026-12-05" } })
    fireEvent.click(screen.getByText("Save evidence"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/evidence`, { pbcId: "i1", title: "Age analysis", source: "CLIENT", fileName: "age.xlsx", fileRef: null, description: null, receivedOn: "2026-12-05" }))
  })

  it("shows the server's refusal", async () => {
    wire(overview)
    wrap(<PbcSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Accept PBC-002"))
    api.post.mockRejectedValue({ response: { data: { message: "Record the evidence received before accepting" } } })
    fireEvent.click(screen.getByText("Confirm: Accept"))
    expect(await screen.findByText(/before accepting/)).toBeTruthy()
  })

  it("is read-only when completed or without manage rights", async () => {
    wire(overview)
    wrap(<PbcSection id="e1" status="COMPLETED" manage />)
    await screen.findByText(/2 open/)
    expect(screen.queryByLabelText("Request")).toBeNull()
    expect(screen.queryByText("Return PBC-002")).toBeNull()
    cleanup()
    wrap(<PbcSection id="e1" status="FIELDWORK" manage={false} />)
    await screen.findByText(/2 open/)
    expect(screen.queryByText("Accept PBC-002")).toBeNull()
  })
})
