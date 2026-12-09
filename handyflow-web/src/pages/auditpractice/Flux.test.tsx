// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { FluxSection } from "./EngagementFlux"
import { thresholdProblem } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1/flux"
const row = (o: any = {}) => ({ caption: "Cash", current: 160, prior: 100, change: 60, changePercent: 60, flagged: true, explanation: null, explainedAt: null, versions: 0, ...o })
const flux = (rows: any[], s: any = { percentThreshold: 10, amountThreshold: null }) => ({ settings: s, rows, flaggedCount: rows.filter(r => r.flagged).length, unexplained: rows.filter(r => r.flagged && !r.explanation).length })

describe("threshold helper", () => {
  it("accepts blanks and non-negative numbers only", () => {
    expect(thresholdProblem("", "")).toBeNull()
    expect(thresholdProblem("10", "500")).toBeNull()
    expect(thresholdProblem("-1", "")).toMatch(/percentage/)
    expect(thresholdProblem("", "abc")).toMatch(/amount/)
  })
})

describe("FluxSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("flags a line and records an explanation", async () => {
    api.get.mockImplementation(() => ok(flux([row()])))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<FluxSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/Flagged, needs an explanation/)
    expect(screen.getByText(/1 flagged, 1 without an explanation/)).toBeTruthy()
    fireEvent.click(screen.getByText("Explain Cash"))
    expect((screen.getByText("Save explanation") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Explanation"), { target: { value: "New customer" } })
    fireEvent.click(screen.getByText("Save explanation"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/explanations`, { caption: "Cash", text: "New customer" }))
  })

  it("saves the firm's thresholds", async () => {
    api.get.mockImplementation(() => ok(flux([row({ flagged: false })], { percentThreshold: null, amountThreshold: null })))
    api.put.mockResolvedValue({ data: { data: {} } })
    wrap(<FluxSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText("No thresholds set, so nothing is flagged.")
    fireEvent.click(screen.getByText("Set thresholds"))
    fireEvent.change(screen.getByLabelText("Percentage threshold"), { target: { value: "10" } })
    fireEvent.change(screen.getByLabelText("Amount threshold"), { target: { value: "5000" } })
    fireEvent.click(screen.getByText("Save thresholds"))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith(`${B}/settings`, { percentThreshold: 10, amountThreshold: 5000 }))
  })

  it("offers a new explanation, not an edit, when one exists", async () => {
    api.get.mockImplementation((u: string) => ok(u.endsWith("/history") ? [{ explanation: "Newer", at: "2026-12-09T10:00:00Z" }, { explanation: "Older", at: "2026-12-08T10:00:00Z" }]
      : flux([row({ explanation: "Newer", versions: 2 })])))
    wrap(<FluxSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/Flagged, explained/)
    expect(screen.getByText("Add a new explanation for Cash")).toBeTruthy()
    fireEvent.click(screen.getByText("History of Cash (2)"))
    await screen.findByText(/Older/)
  })

  it("has no controls when closed or read-only", async () => {
    api.get.mockImplementation(() => ok(flux([row()])))
    wrap(<FluxSection id="e1" status="CLOSED" manage />)
    await screen.findByText(/Flagged, needs an explanation/)
    expect(screen.queryByText("Explain Cash")).toBeNull()
    expect(screen.queryByText("Set thresholds")).toBeNull()
  })

  it("says what is missing when there is no lead schedule", async () => {
    api.get.mockImplementation(() => ok(flux([])))
    wrap(<FluxSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/Nothing to review yet/)
  })
})
