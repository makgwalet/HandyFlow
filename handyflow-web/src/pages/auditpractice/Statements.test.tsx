// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { StatementsSection } from "./EngagementStatements"
import { fsLineProblem, statementsCsv } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1"
const p = (c: number | null, r: number | null) => ({ current: c, prior: r })
const draft = (o: any = {}) => ({ hasCurrent: true, hasPrior: true, unclassified: [],
  position: [{ label: "Current assets", cls: "ASSET", items: [{ caption: "Bank", current: 1500, prior: 200 }], total: p(1500, 200) }, { label: "Equity", cls: "EQUITY", items: [{ caption: "Share capital", current: 1000, prior: 100 }], total: p(1000, 100) }],
  profit: [{ label: "Income", cls: "INCOME", items: [{ caption: "Revenue", current: 500, prior: 100 }], total: p(500, 100) }],
  totals: { assets: p(1500, 200), liabilities: p(0, 0), equity: p(1000, 100), result: p(500, 100), equityAndLiabilities: p(1500, 200), difference: p(0, 0), income: p(500, 100), expenses: p(0, 0) }, ...o })
const wire = (lines: any[], d: any) => api.get.mockImplementation((u: string) => u.endsWith("/statement-lines") ? ok(lines) : u.endsWith("/statements") ? ok(d) : ok([]))

describe("statement helpers", () => {
  it("checks a layout line and writes CSV", () => {
    expect(fsLineProblem("", "x", "")).toMatch(/statement line/)
    expect(fsLineProblem("Bank", "", "")).toMatch(/heading/)
    expect(fsLineProblem("Bank", "Current assets", "", "ifrs-full:Cash")).toBeNull()
    expect(fsLineProblem("Bank", "Current assets", "", "")).toBeNull()
    expect(fsLineProblem("Bank", "Current assets", "", "Cash")).toMatch(/prefix:ElementName/)
    expect(fsLineProblem("Bank", "x", "abc")).toMatch(/whole number/)
    expect(fsLineProblem("Bank", "x", "5")).toBeNull()
    const csv = statementsCsv(draft()).split("\n")
    expect(csv[0]).toBe("Statement,Heading,Line,Current year,Prior year")
    expect(csv).toContain("Financial position,Current assets,Bank,1500,200")
    expect(csv).toContain("Profit or loss,Income,Total income,500,100")
  })
})

describe("StatementsSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("shows the draft statements, the balance check and the draft-only caveat", async () => {
    wire([], draft())
    wrap(<StatementsSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText("Statement of financial position")
    expect(screen.getByText("Statement of profit or loss")).toBeTruthy()
    expect(screen.getByText("Total equity and liabilities")).toBeTruthy()
    expect(screen.getByText(/no notes, accounting policies, directors' report or disclosures/)).toBeTruthy()
    expect(screen.queryByText(/does not balance/)).toBeNull()
  })

  it("warns when it does not balance and lists lines that are not laid out", async () => {
    wire([], draft({ unclassified: ["Mystery"], totals: { ...draft().totals, difference: p(60, 0) } }))
    wrap(<StatementsSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/does not balance by 60/)
    expect(screen.getByText(/Mystery/)).toBeTruthy()
  })

  it("asks for a trial balance when there is none, and adds a layout line", async () => {
    wire([], { hasCurrent: false, hasPrior: false, position: [], profit: [], unclassified: [], totals: draft().totals })
    api.post.mockResolvedValue({ data: { data: [] } })
    wrap(<StatementsSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/Import a current-year trial balance/)
    fireEvent.change(screen.getByLabelText("Statement line"), { target: { value: "Bank" } })
    fireEvent.change(screen.getByLabelText("Heading"), { target: { value: "Current assets" } })
    fireEvent.click(screen.getByText("Add line"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/statement-lines`, { caption: "Bank", cls: "ASSET", section: "Current assets", sortOrder: null, tagElement: null }))
  })

  it("cannot change the layout once the engagement is completed", async () => {
    wire([{ id: "l1", caption: "Bank", cls: "ASSET", section: "Current assets", sortOrder: 1 }], draft())
    wrap(<StatementsSection id="e1" status="COMPLETED" manage />)
    await screen.findByText("Statement of financial position")
    expect(screen.queryByText("Add line")).toBeNull()
    expect(screen.queryByText("Remove Bank")).toBeNull()
  })

  it("shows the ratios from the draft, saying it is not a conclusion and why there is no current ratio", async () => {
    wire([], draft())
    wrap(<StatementsSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText("Ratios from the draft")
    expect(screen.getByText("Profit margin")).toBeTruthy()
    expect(screen.getAllByText("100.0%").length).toBeGreaterThan(0)
    expect(screen.getByText(/not conclusions/)).toBeTruthy()
    expect(screen.getByText(/no current ratio/)).toBeTruthy()
  })
})
