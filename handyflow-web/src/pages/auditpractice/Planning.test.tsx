// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MaterialitySection, RiskSection } from "./EngagementPlanning"
import { computeMateriality, materialityProblem, riskProblem, suggestedLevel } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1"

describe("planning helpers", () => {
  it("computes materiality to the cent, like the server", () => {
    expect(computeMateriality(1234567.89, 1.5, 75, 5)).toEqual({ overall: 18518.52, performance: 13888.89, trivial: 925.93 })
  })
  it("asks for every input and the reason", () => {
    expect(materialityProblem(0, 1, 75, 5, "x")).toMatch(/benchmark amount/)
    expect(materialityProblem(10, 0, 75, 5, "x")).toMatch(/benchmark percentage/)
    expect(materialityProblem(10, 1, 101, 5, "x")).toMatch(/performance materiality/)
    expect(materialityProblem(10, 1, 75, 5, " ")).toMatch(/why/)
    expect(materialityProblem(10, 1, 75, 5, "Stable")).toBeNull()
  })
  it("suggests the higher rating and needs a reason to differ", () => {
    expect(suggestedLevel("LOW", "HIGH")).toBe("HIGH")
    expect(riskProblem("Revenue", "HIGH", "LOW", "MEDIUM", "")).toMatch(/reason/)
    expect(riskProblem("Revenue", "HIGH", "LOW", "MEDIUM", "Controls tested")).toBeNull()
    expect(riskProblem("Revenue", "HIGH", "LOW", "", "")).toBeNull()
    expect(riskProblem(" ", "HIGH", "LOW", "", "")).toMatch(/area/)
  })
})

describe("MaterialitySection", () => {
  beforeEach(() => { Object.values(api).forEach(m => m.mockReset()); api.post.mockResolvedValue({ data: {} }) })
  afterEach(() => cleanup())

  it("previews the figures and records a version", async () => {
    api.get.mockImplementation(() => ok([]))
    wrap(<MaterialitySection id="e1" status="PLANNING" manage />)
    expect(await screen.findByText("No materiality recorded yet.")).toBeTruthy()
    const set = (l: string, v: string) => fireEvent.change(screen.getByLabelText(l), { target: { value: v } })
    set("Benchmark amount", "1000000"); set("Benchmark percentage", "1"); set("Performance percentage", "75"); set("Clearly trivial percentage", "5"); set("Rationale", "Stable revenue")
    expect(screen.getByText(/Overall 10[\s, ]?000[.,]00/)).toBeTruthy()
    fireEvent.click(screen.getByText("Record materiality"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/materiality`, { benchmark: "REVENUE", benchmarkAmount: 1000000, benchmarkPct: 1, performancePct: 75, trivialPct: 5, rationale: "Stable revenue" }))
  })

  it("shows the version in force, offers approval, and shows the server's refusal", async () => {
    const m = { id: "m2", version: 2, benchmark: "REVENUE", benchmarkAmount: 1000, benchmarkPct: 1, overall: 10, performancePct: 75, performance: 7.5, trivialPct: 5, trivial: 0.5, rationale: "Why", approvedBy: null }
    api.get.mockImplementation(() => ok([m, { ...m, id: "m1", version: 1, approvedBy: "u9" }]))
    wrap(<MaterialitySection id="e1" status="FIELDWORK" manage />)
    expect(await screen.findByText(/Version 2 \(in force\)/)).toBeTruthy()
    api.post.mockRejectedValue({ response: { data: { message: "Someone other than the person who set it must approve" } } })
    fireEvent.click(screen.getByText("Approve (a second person)"))
    expect(await screen.findByText(/Someone other than the person who set it/)).toBeTruthy()
    expect(api.post).toHaveBeenCalledWith(`${B}/materiality/m2/approve`, {})
  })

  it("offers no changes once the engagement is completed", async () => {
    api.get.mockImplementation(() => ok([]))
    wrap(<MaterialitySection id="e1" status="COMPLETED" manage />)
    await screen.findByText("No materiality recorded yet.")
    expect(screen.queryByLabelText("Benchmark amount")).toBeNull()
  })
})

describe("RiskSection", () => {
  beforeEach(() => { Object.values(api).forEach(m => m.mockReset()); api.post.mockResolvedValue({ data: {} }); api.put.mockResolvedValue({ data: {} }); api.delete.mockResolvedValue({ data: {} }) })
  afterEach(() => cleanup())

  it("asks for a reason only when the final rating differs from the suggestion", async () => {
    api.get.mockImplementation(() => ok([]))
    wrap(<RiskSection id="e1" status="PLANNING" manage />)
    await screen.findByText("No risks recorded yet.")
    fireEvent.change(screen.getByLabelText("Risk area"), { target: { value: "Revenue" } })
    fireEvent.change(screen.getByLabelText("Inherent risk"), { target: { value: "HIGH" } })
    fireEvent.change(screen.getByLabelText("Control risk"), { target: { value: "LOW" } })
    expect(screen.queryByLabelText("Reason for the different rating")).toBeNull()
    fireEvent.change(screen.getByLabelText("Final rating"), { target: { value: "MEDIUM" } })
    expect((screen.getByText("Add risk") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason for the different rating"), { target: { value: "Controls tested" } })
    fireEvent.click(screen.getByText("Add risk"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/risks`, expect.objectContaining({ area: "Revenue", inherentRisk: "HIGH", controlRisk: "LOW", finalLevel: "MEDIUM", overrideReason: "Controls tested" })))
  })

  it("lists risks with the override reason and lets a risk be changed", async () => {
    const r = { id: "r1", area: "Inventory", assertion: "EXISTENCE", inherentRisk: "HIGH", controlRisk: "LOW", suggestedLevel: "HIGH", finalLevel: "MEDIUM", overrideReason: "Count attended", significant: true, fraudRisk: false, response: "Attend the count" }
    api.get.mockImplementation(() => ok([r]))
    wrap(<RiskSection id="e1" status="FIELDWORK" manage />)
    expect(await screen.findByText(/changed because: Count attended/)).toBeTruthy()
    expect(screen.getByText(/· Significant risk/)).toBeTruthy()
    fireEvent.click(screen.getByText("Change"))
    fireEvent.click(screen.getByText("Save change"))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith(`${B}/risks/r1`, expect.objectContaining({ area: "Inventory", finalLevel: "MEDIUM", overrideReason: "Count attended", significant: true })))
  })

  it("is read-only without manage rights", async () => {
    api.get.mockImplementation(() => ok([{ id: "r1", area: "Cash", assertion: null, inherentRisk: "LOW", controlRisk: "LOW", suggestedLevel: "LOW", finalLevel: "LOW", overrideReason: null, significant: false, fraudRisk: false, response: null }]))
    wrap(<RiskSection id="e1" status="PLANNING" manage={false} />)
    await screen.findByText("Cash")
    expect(screen.queryByText("Change")).toBeNull()
    expect(screen.queryByLabelText("Risk area")).toBeNull()
  })
})

describe("risk history", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(cleanup)
  const ev = (o: any) => ({ riskId: "r1", action: "CHANGED", area: "Inventory", suggestedLevel: "HIGH", finalLevel: "MEDIUM", overrideReason: "Count attended", significant: true, fraudRisk: false, at: "2026-12-01T08:00:00Z", ...o })
  it("loads only when asked and shows added, changed and removed risks", async () => {
    api.get.mockImplementation((u: string) => ok(u.endsWith("/risks/history") ? [ev({}), ev({ action: "REMOVED", area: "Payroll", finalLevel: "LOW", suggestedLevel: "LOW", overrideReason: null, significant: false })] : []))
    wrap(<RiskSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText("No risks recorded yet.")
    expect(api.get).not.toHaveBeenCalledWith(`${B}/risks/history`)
    fireEvent.click(screen.getByText("Show risk history"))
    expect(await screen.findByText(/Payroll/)).toBeTruthy()
    expect(screen.getByText("Removed")).toBeTruthy()
    expect(screen.getByText(/suggested High; Count attended/)).toBeTruthy()
    fireEvent.click(screen.getByText("Hide risk history"))
    expect(screen.queryByText("Removed")).toBeNull()
  })
  it("says so when there is no history and when it cannot load", async () => {
    api.get.mockImplementation((u: string) => u.endsWith("/risks/history") ? ok([]) : ok([]))
    wrap(<RiskSection id="e1" status="FIELDWORK" manage={false} />)
    fireEvent.click(await screen.findByText("Show risk history"))
    expect(await screen.findByText("No changes recorded yet.")).toBeTruthy()
    cleanup()
    api.get.mockImplementation((u: string) => u.endsWith("/risks/history") ? Promise.reject(new Error("x")) : ok([]))
    wrap(<RiskSection id="e1" status="FIELDWORK" manage={false} />)
    fireEvent.click(await screen.findByText("Show risk history"))
    expect((await screen.findByRole("alert")).textContent).toMatch(/Could not load the history/)
  })
})
