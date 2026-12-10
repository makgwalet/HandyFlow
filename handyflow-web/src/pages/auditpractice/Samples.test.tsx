// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { SampleSection } from "./EngagementSamples"
import { selectProblem, sampleCompleteProblem, sampleProblem, sampleResultProblem } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1/samples"
const row = (o: any = {}) => ({ id: "s1", ref: "SAMP-001", title: "Large debtors", status: "OPEN", items: 2, tested: 0, exceptions: 0, ...o })
const item = (o: any = {}) => ({ id: "i1", seq: 1, itemRef: "INV-1", description: "Acme", amount: 100, result: "PENDING", note: null, ...o })
const detail = (o: any = {}) => ({ id: "s1", ref: "SAMP-001", title: "Large debtors", populationDesc: "All debtors", populationCount: 50, populationValue: 1000, selectionBasis: "Over 100", status: "OPEN", conclusion: null, selectionMethod: "JUDGMENTAL", seed: null, populationHash: null,
  items: [item(), item({ id: "i2", seq: 2, itemRef: "INV-2", amount: 150 })], tested: 0, exceptions: 0, sampleValue: 250, coveragePercent: 25, exceptionRate: null, ...o })
function wire(rows: any[], d: any = detail()) {
  api.get.mockImplementation((u: string) => ok(u.endsWith("/samples") ? rows : d))
  api.post.mockResolvedValue({ data: { data: { id: "s1", added: 1, skippedExisting: 0, problems: [] } } })
  api.delete.mockResolvedValue({ data: {} })
}

describe("sample helpers", () => {
  it("checks the rules", () => {
    expect(sampleProblem("", "p", "b")).toMatch(/title/)
    expect(sampleProblem("t", "", "b")).toMatch(/population/)
    expect(sampleProblem("t", "p", " ")).toMatch(/why/)
    expect(sampleProblem("t", "p", "b")).toBeNull()
    expect(sampleResultProblem("EXCEPTION", "")).toMatch(/exception/)
    expect(sampleResultProblem("NO_EXCEPTION", "")).toBeNull()
    expect(sampleCompleteProblem(0, 0, "x")).toMatch(/items/)
    expect(sampleCompleteProblem(3, 2, "x")).toMatch(/1 not yet tested/)
    expect(sampleCompleteProblem(3, 3, " ")).toMatch(/conclusion/)
    expect(sampleCompleteProblem(3, 3, "ok")).toBeNull()
  })
})

describe("selection helpers", () => {
  it("checks the request", () => {
    expect(selectProblem("t", "p", "", "a\nb")).toMatch(/size/)
    expect(selectProblem("t", "p", "3", "a\nb")).toMatch(/more than the population \(2\)/)
    expect(selectProblem("t", "p", "1", "")).toMatch(/Paste/)
    expect(selectProblem("t", "p", "2", "a\nb\n")).toBeNull()
  })
})

describe("SampleSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("starts a sample with the reason for the selection", async () => {
    wire([])
    wrap(<SampleSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText("No samples yet.")
    expect((screen.getByText("Start sample") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Sample title"), { target: { value: "Large debtors" } })
    fireEvent.change(screen.getByLabelText("Population"), { target: { value: "All debtors" } })
    fireEvent.change(screen.getByLabelText("Why these items"), { target: { value: "Over 100" } })
    fireEvent.change(screen.getByLabelText("Population value"), { target: { value: "1000" } })
    fireEvent.click(screen.getByText("Start sample"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(B, { title: "Large debtors", populationDesc: "All debtors", populationCount: null, populationValue: 1000, selectionBasis: "Over 100" }))
  })

  it("shows coverage and adds pasted items", async () => {
    wire([row()])
    wrap(<SampleSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Open SAMP-001"))
    await screen.findByText(/25% of the population value/)
    fireEvent.change(screen.getByLabelText("Items to add"), { target: { value: "INV-3, Beta, 10" } })
    fireEvent.click(screen.getByText("Add items"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/s1/items`, { text: "INV-3, Beta, 10" }))
    await screen.findByText(/1 added, 0 already in the sample/)
  })

  it("will not save an exception without its note", async () => {
    wire([row()])
    wrap(<SampleSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Open SAMP-001"))
    fireEvent.click(await screen.findByText("Test INV-1"))
    fireEvent.change(screen.getByLabelText("Result"), { target: { value: "EXCEPTION" } })
    expect((screen.getByText("Save result") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Note"), { target: { value: "Dated after year end" } })
    fireEvent.click(screen.getByText("Save result"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/s1/items/i1/result`, { result: "EXCEPTION", note: "Dated after year end" }))
  })

  it("completes only when every item is tested and a conclusion is written", async () => {
    wire([row({ tested: 2 })], detail({ tested: 2, items: [item({ result: "NO_EXCEPTION" }), item({ id: "i2", itemRef: "INV-2", result: "NO_EXCEPTION" })] }))
    wrap(<SampleSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Open SAMP-001"))
    await screen.findByText("Record the conclusion.")
    fireEvent.change(screen.getByLabelText("Conclusion"), { target: { value: "No further work" } })
    fireEvent.click(screen.getByText("Complete sample"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/s1/complete`, { conclusion: "No further work" }))
  })

  it("is read-only once completed", async () => {
    wire([row({ status: "COMPLETED" })], detail({ status: "COMPLETED", conclusion: "Done", tested: 2 }))
    wrap(<SampleSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Open SAMP-001"))
    await screen.findByText(/can no longer be changed/)
    expect(screen.queryByText("Add items")).toBeNull()
    expect(screen.queryByText("Test INV-1")).toBeNull()
  })

  it("hides the controls without manage permission or on a closed engagement", async () => {
    wire([])
    wrap(<SampleSection id="e1" status="CLOSED" manage />)
    await screen.findByText("No samples yet.")
    expect(screen.queryByText("Start sample")).toBeNull()
    cleanup()
    wire([])
    wrap(<SampleSection id="e1" status="FIELDWORK" manage={false} />)
    await screen.findByText("No samples yet.")
    expect(screen.queryByText("Start sample")).toBeNull()
  })

  it("selects a random sample and shows the seed", async () => {
    wire([], detail({ selectionMethod: "RANDOM", seed: 42, populationHash: "abcdef0123456789" }))
    wrap(<SampleSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText("No samples yet.")
    fireEvent.change(screen.getByLabelText("Selection title"), { target: { value: "Debtors" } })
    fireEvent.change(screen.getByLabelText("Selection population"), { target: { value: "All debtors" } })
    fireEvent.change(screen.getByLabelText("Sample size"), { target: { value: "1" } })
    fireEvent.change(screen.getByLabelText("Seed"), { target: { value: "42" } })
    fireEvent.change(screen.getByLabelText("Population list"), { target: { value: "A,x,1\nB,y,2" } })
    fireEvent.click(screen.getByText("Select sample"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/select`, { title: "Debtors", populationDesc: "All debtors", method: "RANDOM", size: 1, seed: 42, threshold: null, bands: null, sizes: null, note: null, text: "A,x,1\nB,y,2" }))
    await screen.findByText(/Seed 42/)
  })

  it("asks for a threshold when choosing high-value selection", async () => {
    wire([], detail({ selectionMethod: "HIGH_VALUE", seed: 7, populationHash: "abcdef0123456789" }))
    wrap(<SampleSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText("No samples yet.")
    fireEvent.change(screen.getByLabelText("Selection method"), { target: { value: "HIGH_VALUE" } })
    fireEvent.change(screen.getByLabelText("Selection title"), { target: { value: "Debtors" } })
    fireEvent.change(screen.getByLabelText("Selection population"), { target: { value: "All debtors" } })
    fireEvent.change(screen.getByLabelText("Population list"), { target: { value: "A,x,1\nB,y,2\nC,z,500" } })
    fireEvent.change(screen.getByLabelText("Sample size"), { target: { value: "1" } })
    expect((screen.getByText("Select sample") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Threshold"), { target: { value: "100" } })
    fireEvent.change(screen.getByLabelText("Seed"), { target: { value: "7" } })
    fireEvent.click(screen.getByText("Select sample"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/select`, { title: "Debtors", populationDesc: "All debtors", method: "HIGH_VALUE", size: 1, threshold: 100, bands: null, sizes: null, seed: 7, note: null, text: "A,x,1\nB,y,2\nC,z,500" }))
  })

  it("asks for band limits and a number to draw from each stratum", async () => {
    wire([], detail({ selectionMethod: "STRATIFIED", seed: 9, populationHash: "abcdef0123456789" }))
    wrap(<SampleSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText("No samples yet.")
    fireEvent.change(screen.getByLabelText("Selection method"), { target: { value: "STRATIFIED" } })
    expect(screen.queryByLabelText("Sample size")).toBeNull()
    fireEvent.change(screen.getByLabelText("Selection title"), { target: { value: "Debtors" } })
    fireEvent.change(screen.getByLabelText("Selection population"), { target: { value: "All debtors" } })
    fireEvent.change(screen.getByLabelText("Population list"), { target: { value: "A,x,1\nB,y,200\nC,z,5000" } })
    fireEvent.change(screen.getByLabelText("Band limits"), { target: { value: "100, 1000" } })
    fireEvent.change(screen.getByLabelText("Number to draw from each stratum"), { target: { value: "1, 1" } })
    expect((screen.getByText("Select sample") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Number to draw from each stratum"), { target: { value: "1, 1, 1" } })
    fireEvent.change(screen.getByLabelText("Seed"), { target: { value: "9" } })
    fireEvent.click(screen.getByText("Select sample"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/select`, { title: "Debtors", populationDesc: "All debtors", method: "STRATIFIED", size: null, threshold: null, bands: "100, 1000", sizes: "1, 1, 1", seed: 9, note: null, text: "A,x,1\nB,y,200\nC,z,5000" }))
  })
})
