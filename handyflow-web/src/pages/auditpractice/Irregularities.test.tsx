// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { IrregularitySection, OpenIrregularities, trackText } from "./EngagementIrregularities"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const none = { status: "NOT_STARTED", dueDate: null, daysLeft: null }
const m = (o: any = {}) => ({ id: "m1", reference: "RI-0001", engagementId: "e1", engagementReference: "ENG-0001", category: "REPORTABLE_IRREGULARITY", description: "Funds moved without approval", identifiedOn: "2026-12-01",
  status: "ASSESSING", firstReportSentOn: null, boardNotifiedOn: null, secondReportSentOn: null, secondReportOutcome: null, conclusionNote: null, tracker: { boardNotice: none, secondReport: none }, needsAttention: false, history: [], ...o })
const B = "/api/v1/audit-practice"

describe("trackText", () => {
  it("says nothing before the first report, then counts days", () => {
    expect(trackText("Second report", none)).toBe("")
    expect(trackText("Notice to the board", { status: "DUE", dueDate: "2026-12-11", daysLeft: 1 })).toBe("Notice to the board: due 2026-12-11 · 1 day left")
    expect(trackText("Notice to the board", { status: "DUE", dueDate: "2026-12-10", daysLeft: 0 })).toMatch(/today/)
    expect(trackText("Notice to the board", { status: "OVERDUE", dueDate: "2026-12-04", daysLeft: -6 })).toBe("Notice to the board: overdue, was due 2026-12-04 · 6 days ago")
    expect(trackText("Second report", { status: "DONE_LATE", dueDate: "2027-01-07", daysLeft: null })).toMatch(/after the due date/)
  })
})

describe("IrregularitySection", () => {
  beforeEach(() => Object.values(api).forEach(x => x.mockReset()))
  afterEach(() => cleanup())

  it("records a new matter", async () => {
    api.get.mockImplementation(() => ok([]))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<IrregularitySection id="e1" manage />)
    await screen.findByText("Nothing recorded on this engagement.")
    expect((screen.getByText("Record matter") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Date identified"), { target: { value: "2026-12-01" } })
    fireEvent.change(screen.getByLabelText("What was identified"), { target: { value: "Funds moved" } })
    fireEvent.click(screen.getByText("Record matter"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/engagements/e1/irregularities`, { category: "REPORTABLE_IRREGULARITY", description: "Funds moved", identifiedOn: "2026-12-01" }))
  })

  it("records the first report with its date", async () => {
    api.get.mockImplementation(() => ok([m()]))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<IrregularitySection id="e1" manage />)
    await screen.findByText("RI-0001")
    fireEvent.click(screen.getByText("Record first report sent"))
    fireEvent.change(screen.getByLabelText("Date sent"), { target: { value: "2026-12-05" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/irregularities/m1/first-report`, { sentOn: "2026-12-05", note: null }))
  })

  it("offers the next step only for the state the matter is in, and shows the countdown", async () => {
    api.get.mockImplementation(() => ok([m({ status: "REPORTED", firstReportSentOn: "2026-12-01", needsAttention: true,
      tracker: { boardNotice: { status: "OVERDUE", dueDate: "2026-12-04", daysLeft: -6 }, secondReport: { status: "DUE", dueDate: "2026-12-31", daysLeft: 21 } } })]))
    wrap(<IrregularitySection id="e1" manage />)
    await screen.findByText(/Notice to the board: overdue/)
    expect(screen.getByText(/Second report: due 2026-12-31 · 21 days left/)).toBeTruthy()
    expect(screen.queryByText("Record first report sent")).toBeNull()
    expect(screen.getByText("Record notice to the board")).toBeTruthy()
    expect(screen.getByText("Record second report sent")).toBeTruthy()
  })

  it("sends the outcome with the second report", async () => {
    api.get.mockImplementation(() => ok([m({ status: "REPORTED", firstReportSentOn: "2026-12-01", boardNotifiedOn: "2026-12-02" })]))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<IrregularitySection id="e1" manage />)
    await screen.findByText("RI-0001")
    expect(screen.queryByText("Record notice to the board")).toBeNull()
    fireEvent.click(screen.getByText("Record second report sent"))
    fireEvent.change(screen.getByLabelText("Date sent"), { target: { value: "2026-12-09" } })
    fireEvent.change(screen.getByLabelText("Outcome stated in the second report"), { target: { value: "CONTINUING" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/irregularities/m1/second-report`, { sentOn: "2026-12-09", outcome: "CONTINUING", note: null }))
  })

  it("needs a reason to conclude as not reportable, and offers no edit or delete", async () => {
    api.get.mockImplementation(() => ok([m()]))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<IrregularitySection id="e1" manage />)
    await screen.findByText("RI-0001")
    fireEvent.click(screen.getByText("Conclude: not reportable"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Why"), { target: { value: "No unlawful act" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/irregularities/m1/conclude`, { note: "No unlawful act" }))
    expect(screen.queryByText(/Delete|Edit/)).toBeNull()
  })

  it("shows no buttons without the manage permission, and a server refusal", async () => {
    api.get.mockImplementation(() => ok([m()]))
    wrap(<IrregularitySection id="e1" manage={false} />)
    await screen.findByText("RI-0001")
    expect(screen.queryByText("Record matter")).toBeNull()
    expect(screen.queryByText("Record first report sent")).toBeNull()
  })

  it("shows a refusal from the server", async () => {
    api.get.mockImplementation(() => ok([m()]))
    api.post.mockRejectedValue({ response: { data: { message: "Only a partner or manager on the engagement team can record this" } } })
    wrap(<IrregularitySection id="e1" manage />)
    await screen.findByText("RI-0001")
    fireEvent.click(screen.getByText("Record first report sent"))
    fireEvent.click(screen.getByText("Save"))
    await screen.findByText(/Only a partner or manager/)
  })
})

describe("OpenIrregularities", () => {
  beforeEach(() => api.get.mockReset())
  afterEach(() => cleanup())
  it("lists open matters and is silent when there are none or the reply is not a list", async () => {
    api.get.mockImplementation(() => ok([m({ status: "REPORTED", needsAttention: true, tracker: { boardNotice: { status: "OVERDUE", dueDate: "2026-12-04", daysLeft: -6 }, secondReport: none } })]))
    const { unmount } = wrap(<OpenIrregularities />)
    await screen.findByText(/RI-0001 · ENG-0001/)
    unmount(); cleanup()
    api.get.mockImplementation(() => ok({ firm: {} }))
    const r = wrap(<OpenIrregularities />)
    await waitFor(() => expect(api.get).toHaveBeenCalled())
    expect(r.container.textContent).toBe("")
  })
})
