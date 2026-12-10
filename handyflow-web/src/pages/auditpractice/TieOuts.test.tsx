// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { TieOutSection } from "./EngagementTieOuts"
import { tieOutProblem, tickProblem } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice"
const row = (o: any = {}) => ({ id: "t1", ref: "TIE-001", description: "Bank balance", workpaperId: null, workpaperRef: null, labelA: "Ledger", amountA: 100, labelB: "Statement", amountB: 90, difference: 10, explanation: null, tickId: null, tickSymbol: null, state: "UNEXPLAINED", ...o })
const wire = (items: any[], ticks: any[] = []) => api.get.mockImplementation((u: string) => {
  if (u.endsWith("/tieouts")) return ok({ items, summary: { agree: items.filter(i => i.state === "AGREES").length, explained: items.filter(i => i.state === "EXPLAINED").length, unexplained: items.filter(i => i.state === "UNEXPLAINED").length } })
  if (u.endsWith("/tick-marks")) return ok(ticks)
  return ok([])
})

describe("tie-out helpers", () => {
  it("checks the entries", () => {
    expect(tieOutProblem("", "a", "1", "b", "1")).toMatch(/what is being/)
    expect(tieOutProblem("x", "", "1", "b", "1")).toMatch(/both sources/)
    expect(tieOutProblem("x", "a", "z", "b", "1")).toMatch(/numbers/)
    expect(tieOutProblem("x", "a", "1", "b", "1")).toBeNull()
    expect(tickProblem("A B", "m")).toMatch(/no spaces/)
    expect(tickProblem("F", "")).toMatch(/means/)
    expect(tickProblem("F", "Footed")).toBeNull()
  })
})

describe("TieOutSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("shows the difference and what has not been explained", async () => {
    wire([row(), row({ id: "t2", ref: "TIE-002", state: "AGREES", amountB: 100, difference: 0 })])
    wrap(<TieOutSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/1 agree/)
    expect(screen.getByText(/1 agree, 0 with the difference explained, 1 with the difference not explained/)).toBeTruthy()
    expect(screen.getByText(/does not decide whether a difference matters/)).toBeTruthy()
  })

  it("records a tie-out with both sources", async () => {
    wire([])
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<TieOutSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText("No tie-outs recorded.")
    expect((screen.getByText("Add tie-out") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Tie-out description"), { target: { value: "Bank balance" } })
    fireEvent.change(screen.getByLabelText("First source"), { target: { value: "Ledger" } })
    fireEvent.change(screen.getByLabelText("First amount"), { target: { value: "100" } })
    fireEvent.change(screen.getByLabelText("Second source"), { target: { value: "Statement" } })
    fireEvent.change(screen.getByLabelText("Second amount"), { target: { value: "90" } })
    fireEvent.click(screen.getByText("Add tie-out"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/engagements/e1/tieouts`, { description: "Bank balance", workpaperId: null, labelA: "Ledger", amountA: 100, labelB: "Statement", amountB: 90, explanation: null, tickId: null }))
  })

  it("adds a firm tick mark and offers only active ones", async () => {
    wire([], [{ id: "k1", symbol: "F", meaning: "Footed", active: true }, { id: "k2", symbol: "X", meaning: "Old", active: false }])
    api.post.mockResolvedValue({ data: { data: [] } })
    wrap(<TieOutSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText("No tie-outs recorded.")
    await screen.findByText("Switch off F")
    expect(screen.getByText("Switch on X")).toBeTruthy()
    expect(screen.getByText(/switched off/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Tick symbol"), { target: { value: "T" } })
    fireEvent.change(screen.getByLabelText("Tick meaning"), { target: { value: "Traced to invoice" } })
    fireEvent.click(screen.getByText("Add tick mark"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/tick-marks`, { symbol: "T", meaning: "Traced to invoice" }))
  })

  it("is read-only once the engagement is completed", async () => {
    wire([row()])
    wrap(<TieOutSection id="e1" status="COMPLETED" manage />)
    await screen.findByText("TIE-001", { exact: false })
    expect(screen.queryByText("Add tie-out")).toBeNull()
    expect(screen.queryByText("Remove TIE-001")).toBeNull()
  })
})
