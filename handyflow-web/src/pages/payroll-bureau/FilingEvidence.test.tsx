// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"

const getFilingEvidence = vi.fn(), generateFilingDeadlines = vi.fn(), recordFiling = vi.fn(), recordSarsPayment = vi.fn()
const recordSarsOutcome = vi.fn(), uploadEvidence = vi.fn(), downloadEvidence = vi.fn()
vi.mock("../../api/payrollBureau.api", () => ({
  payrollBureauApi: {
    getFilingEvidence: () => getFilingEvidence(), generateFilingDeadlines: (...a: unknown[]) => generateFilingDeadlines(...a),
    recordFiling: (...a: unknown[]) => recordFiling(...a), recordSarsPayment: (...a: unknown[]) => recordSarsPayment(...a),
    recordSarsOutcome: (...a: unknown[]) => recordSarsOutcome(...a), uploadEvidence: (...a: unknown[]) => uploadEvidence(...a),
    downloadEvidence: (...a: unknown[]) => downloadEvidence(...a),
  },
}))
import { BureauFilingEvidencePage } from "./FilingEvidence"
import { filterFilings, fileProblem, needsAttention } from "./evidenceHelpers"
import type { FilingRow } from "../../types/payFilingEvidence.types"

const row = (o: Partial<FilingRow> = {}): FilingRow => ({
  deadlineId: "d1", clientId: "c1", clientName: "Acme", consultantName: "Thandi Nkosi", type: "EMP201", label: "EMP201 · October 2026", dueDate: "2026-11-06",
  state: "PENDING", filedOn: null, filingReference: null, late: false, dueAmount: null, paymentAmount: null, paidOn: null, paymentReference: null,
  outcome: "NONE", outcomeNote: null, missingAcknowledgement: false, files: [], ...o,
})
const overview = (rows: FilingRow[]) => ({ today: "2026-11-27", overdue: rows.filter(r => r.state === "OVERDUE").length,
  missingAcknowledgement: rows.filter(r => r.missingAcknowledgement).length, queried: rows.filter(r => r.outcome === "QUERIED").length, rows })

async function pick(label: string) {
  fireEvent.change(await screen.findByLabelText("Show"), { target: { value: "all" } })
  fireEvent.click(screen.getByText(label))
}

beforeEach(() => { [getFilingEvidence, generateFilingDeadlines, recordFiling, recordSarsPayment, recordSarsOutcome, uploadEvidence, downloadEvidence].forEach(f => f.mockReset()) })
afterEach(cleanup)

describe("helpers", () => {
  it("flags overdue, missing proof and queries", () => {
    expect(needsAttention(row({ state: "OVERDUE" }))).toBe(true)
    expect(needsAttention(row({ state: "FILED", missingAcknowledgement: true }))).toBe(true)
    expect(needsAttention(row({ state: "FILED", outcome: "PENALTY" }))).toBe(true)
    expect(needsAttention(row({ state: "FILED" }))).toBe(false)
    expect(filterFilings([row(), row({ deadlineId: "d2", state: "OVERDUE" })], "attention")).toHaveLength(1)
    expect(filterFilings([row(), row({ deadlineId: "d2", state: "OVERDUE" })], "all")).toHaveLength(2)
  })
  it("checks files", () => {
    expect(fileProblem({ size: 1000, type: "application/pdf" })).toBeNull()
    expect(fileProblem({ size: 0, type: "application/pdf" })).not.toBeNull()
    expect(fileProblem({ size: 2_000_000, type: "application/pdf" })).not.toBeNull()
    expect(fileProblem({ size: 100, type: "text/html" })).not.toBeNull()
  })
})

describe("BureauFilingEvidencePage", () => {
  it("shows overdue and missing acknowledgement", async () => {
    getFilingEvidence.mockResolvedValue(overview([row({ state: "OVERDUE" }), row({ deadlineId: "d2", label: "EMP201 · September 2026", state: "FILED", filedOn: "2026-10-06", filingReference: "EFL-1", missingAcknowledgement: true })]))
    render(<BureauFilingEvidencePage />)
    expect(await screen.findByText("EMP201 · October 2026")).toBeTruthy()
    expect(screen.getAllByText("No acknowledgement")).toHaveLength(2) // the count card and the row
    expect(screen.getByText("EFL-1")).toBeTruthy()
  })
  it("marks a late filing", async () => {
    getFilingEvidence.mockResolvedValue(overview([row({ state: "FILED", filedOn: "2026-11-09", filingReference: "EFL-2", late: true, missingAcknowledgement: true })]))
    render(<BureauFilingEvidencePage />)
    expect(await screen.findByText(/\(late\)/)).toBeTruthy()
  })
  it("records a filing only with a reference", async () => {
    getFilingEvidence.mockResolvedValue(overview([row({ state: "OVERDUE" })]))
    recordFiling.mockResolvedValue(undefined)
    render(<BureauFilingEvidencePage />)
    await pick("Record filing")
    const save = screen.getByText("Save") as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reference"), { target: { value: "EFL-99" } })
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(recordFiling).toHaveBeenCalledWith("d1", "EFL-99", expect.stringMatching(/^\d{4}-\d{2}-\d{2}$/)))
    await waitFor(() => expect(getFilingEvidence).toHaveBeenCalledTimes(2))
  })
  it("records a payment with the amount", async () => {
    getFilingEvidence.mockResolvedValue(overview([row({ state: "FILED", dueAmount: 12500.5 })]))
    recordSarsPayment.mockResolvedValue(undefined)
    render(<BureauFilingEvidencePage />)
    await pick("Payment")
    expect((screen.getByLabelText("Amount") as HTMLInputElement).value).toBe("12500.5")
    fireEvent.change(screen.getByLabelText("Reference"), { target: { value: "7000123456" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(recordSarsPayment).toHaveBeenCalledWith("d1", 12500.5, expect.any(String), "7000123456"))
  })
  it("needs a note for a query", async () => {
    getFilingEvidence.mockResolvedValue(overview([row({ state: "FILED" })]))
    recordSarsOutcome.mockResolvedValue(undefined)
    render(<BureauFilingEvidencePage />)
    await pick("Outcome")
    fireEvent.change(screen.getByLabelText("Outcome"), { target: { value: "QUERIED" } })
    const save = screen.getByText("Save") as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Note"), { target: { value: "Asked for ETI workings" } })
    fireEvent.click(save)
    await waitFor(() => expect(recordSarsOutcome).toHaveBeenCalledWith("d1", "QUERIED", "Asked for ETI workings"))
  })
  it("uploads an acknowledgement", async () => {
    getFilingEvidence.mockResolvedValue(overview([row({ state: "FILED", missingAcknowledgement: true })]))
    uploadEvidence.mockResolvedValue({})
    render(<BureauFilingEvidencePage />)
    await pick("Upload")
    expect((screen.getByLabelText("Kind") as HTMLSelectElement).value).toBe("ACKNOWLEDGEMENT")
    const f = new File(["x"], "ack.pdf", { type: "application/pdf" })
    fireEvent.change(screen.getByLabelText("File"), { target: { files: [f] } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(uploadEvidence).toHaveBeenCalledWith("d1", "ACKNOWLEDGEMENT", f))
  })
  it("refuses a wrong kind of file", async () => {
    getFilingEvidence.mockResolvedValue(overview([row({ state: "FILED" })]))
    render(<BureauFilingEvidencePage />)
    await pick("Upload")
    fireEvent.change(screen.getByLabelText("File"), { target: { files: [new File(["x"], "a.html", { type: "text/html" })] } })
    expect(await screen.findByText("Upload a PDF, PNG or JPEG file.")).toBeTruthy()
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
  })
  it("makes the year's deadlines", async () => {
    getFilingEvidence.mockResolvedValue(overview([]))
    generateFilingDeadlines.mockResolvedValue({ clients: 3 })
    render(<BureauFilingEvidencePage />)
    fireEvent.click(await screen.findByText("Make this year's deadlines"))
    expect(await screen.findByText(/in place for 3 clients/)).toBeTruthy()
  })
  it("shows a load error", async () => {
    getFilingEvidence.mockRejectedValue({ response: { data: { message: "No access" } } })
    render(<BureauFilingEvidencePage />)
    expect(await screen.findByText("No access")).toBeTruthy()
  })
})
