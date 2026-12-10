// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { JournalSection } from "./EngagementJournals"
import { NO_CRITERIA, journalCriteriaBody, journalCriteriaProblem } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1/journals"
const sum = (o: any = {}) => ({ id: "j1", ref: "JE-001", label: "Full year", sourceNote: null, lines: 6, entries: 3, unbalancedEntries: 0, firstDate: "2026-01-02", lastDate: "2026-02-28", totalDebit: 10, totalCredit: 10, ...o })
const result = { criteria: "posted on a weekend", entries: 3, matched: 1, truncated: false, shown: [{ entryNo: "J2", postedOn: "2026-02-28", lines: 2, matchedLines: 1, debit: 1234.5, credit: 1000, description: "Adjustment", reasons: ["posted on a weekend"] }] }

describe("journal criteria helpers", () => {
  it("needs a criterion and sensible values", () => {
    expect(journalCriteriaProblem(NO_CRITERIA)).toMatch(/at least one/)
    expect(journalCriteriaProblem({ ...NO_CRITERIA, weekend: true })).toBeNull()
    expect(journalCriteriaProblem({ ...NO_CRITERIA, round: "0" })).toMatch(/more than zero/)
    expect(journalCriteriaProblem({ ...NO_CRITERIA, after: "2026-03-01", before: "2026-02-01" })).toMatch(/after its end/)
    expect(journalCriteriaBody({ ...NO_CRITERIA, round: "1000", postedBy: " anna " })).toMatchObject({ roundMultiple: 1000, postedBy: "anna", minAmount: null, mode: "ANY" })
  })
})

describe("JournalSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("imports a listing", async () => {
    api.get.mockImplementation(() => ok([]))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<JournalSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText("No journal listing imported yet.")
    fireEvent.change(screen.getByLabelText("Journal listing label"), { target: { value: "Full year" } })
    fireEvent.change(screen.getByLabelText("Journal lines"), { target: { value: "J1,2026-01-02,1000,Rent,5,0,anna" } })
    fireEvent.click(screen.getByText("Import journal listing"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(B, { label: "Full year", sourceNote: null, text: "J1,2026-01-02,1000,Rent,5,0,anna" }))
  })

  it("finds entries by the chosen criteria and makes a sample", async () => {
    api.get.mockImplementation(() => ok([sum({ unbalancedEntries: 1 })]))
    api.post.mockImplementation((u: string) => Promise.resolve({ data: { data: u.endsWith("/run") ? result : { ref: "SAMP-002" } } }))
    wrap(<JournalSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/1 entry does not balance/)
    fireEvent.click(screen.getByText("Test JE-001"))
    expect((screen.getByText("Find entries") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.click(screen.getByLabelText("Posted on a weekend"))
    fireEvent.click(screen.getByText("Find entries"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/j1/run`, expect.objectContaining({ weekend: true, roundMultiple: null, mode: "ANY" })))
    await screen.findByText(/J2 · 2026-02-28 · 2 lines/)
    fireEvent.change(screen.getByLabelText("Sample title"), { target: { value: "Weekend journals" } })
    fireEvent.click(screen.getByText("Make a sample of these entries"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/j1/to-sample`, { title: "Weekend journals", criteria: expect.objectContaining({ weekend: true }) }))
    await screen.findByText(/SAMP-002 was made/)
  })

  it("shows an error from the server", async () => {
    api.get.mockImplementation(() => ok([sum()]))
    api.post.mockRejectedValue({ response: { data: { message: "Choose at least one criterion" } } })
    wrap(<JournalSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Test JE-001"))
    fireEvent.click(screen.getByLabelText("No description"))
    fireEvent.click(screen.getByText("Find entries"))
    await screen.findByText("Choose at least one criterion")
  })

  it("has no import or sample controls on a closed engagement", async () => {
    api.get.mockImplementation(() => ok([sum()]))
    api.post.mockResolvedValue({ data: { data: result } })
    wrap(<JournalSection id="e1" status="CLOSED" manage />)
    fireEvent.click(await screen.findByText("Test JE-001"))
    fireEvent.click(screen.getByLabelText("Posted on a weekend"))
    fireEvent.click(screen.getByText("Find entries"))
    await screen.findByText(/J2 · 2026-02-28/)
    expect(screen.queryByText("Make a sample of these entries")).toBeNull()
    expect(screen.queryByText("Import journal listing")).toBeNull()
  })
})

describe("journal whole-listing analysis", () => {
  const analysis = {
    benford: { amounts: 120, digits: [1, 2, 3, 4, 5, 6, 7, 8, 9].map(d => ({ digit: d, count: d === 1 ? 50 : 8, observedPct: d === 1 ? 41.67 : 6.67, expectedPct: 30.1, diffPoints: d === 1 ? 11.57 : -23.43 })), meanAbsDeviationPoints: 4.2, fewAmounts: true },
    duplicates: { windowDays: 3, groups: 1, truncated: false, shown: [{ accountCode: "6000", side: "Debit", amount: 500, from: "2026-03-01", to: "2026-03-04", lines: 3, entries: ["J1", "J2", "J3"], moreEntries: false }] },
    gaps: [{ prefix: "J", from: 1, to: 9, present: 4, missing: 5, missingRanges: ["J3 to J4", "J6 to J8"], moreRanges: false }],
    note: "These pick out things to look at.",
  }
  it("runs only on request, passes the window and shows all three results with the caution", async () => {
    api.get.mockImplementation((u: string) => ok(u.endsWith("/analysis") ? analysis : [sum()]))
    wrap(<JournalSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Test JE-001"))
    expect(api.get).not.toHaveBeenCalledWith(`${B}/j1/analysis`, expect.anything())
    fireEvent.change(screen.getByLabelText("Duplicate window in days"), { target: { value: "3" } })
    fireEvent.click(screen.getByText("Analyse the whole listing"))
    await screen.findByText(/First digits/)
    expect(api.get).toHaveBeenCalledWith(`${B}/j1/analysis`, { params: { windowDays: 3 } })
    expect(screen.getByText(/With so few amounts/)).toBeTruthy()
    expect(screen.getByText(/entries J1, J2, J3/)).toBeTruthy()
    expect(screen.getByText(/5 missing of 9/)).toBeTruthy()
    expect(screen.getByText(/These pick out things to look at/)).toBeTruthy()
  })
  it("shows the server's reason when the analysis is refused", async () => {
    api.get.mockImplementation((u: string) => u.endsWith("/analysis") ? Promise.reject({ response: { data: { message: "The window for duplicates is 0 to 31 days" } } }) : ok([sum()]))
    wrap(<JournalSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Test JE-001"))
    fireEvent.click(screen.getByText("Analyse the whole listing"))
    expect((await screen.findByRole("alert")).textContent).toMatch(/window for duplicates/)
  })
})
