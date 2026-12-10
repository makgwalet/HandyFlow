// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MisstatementSection } from "./EngagementMisstatements"
import { misResolveProblem, misstatementProblem } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1/misstatements"
const row = (o: any = {}) => ({ id: "m1", ref: "MIS-001", description: "Cut-off error", kind: "FACTUAL", caption: "Revenue", accountCode: "4000", profitEffect: -30000, netAssetsEffect: -30000, sampleRef: null, status: "IDENTIFIED", response: null, belowTrivial: false, ...o })
const ov = (items: any[], s: any = {}, mat: any = { overall: 100000, performance: 75000, trivial: 5000 }) => ({ items, materiality: mat,
  summary: { identified: 0, adjusted: 0, unadjusted: 0, belowTrivial: 0, unadjustedProfitNet: 0, unadjustedProfitGross: 0, unadjustedNetAssetsNet: 0, unadjustedNetAssetsGross: 0, unadjustedAggregate: 0,
    against: [{ name: "Overall materiality", amount: 100000, atOrAbove: false }, { name: "Clearly trivial", amount: 5000, atOrAbove: true }], ...s } })

describe("misstatement helpers", () => {
  it("checks the entry", () => {
    expect(misstatementProblem("", "1", "")).toMatch(/Describe/)
    expect(misstatementProblem("x", "", "")).toMatch(/profit, on net assets/)
    expect(misstatementProblem("x", "abc", "")).toMatch(/number/)
    expect(misstatementProblem("x", "-5", "")).toBeNull()
    expect(misResolveProblem(" ")).toMatch(/response/)
  })
})

describe("MisstatementSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("records a misstatement with a signed effect", async () => {
    api.get.mockImplementation(() => ok(ov([])))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<MisstatementSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText("No misstatements recorded.")
    expect((screen.getByText("Add misstatement") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Misstatement description"), { target: { value: "Cut-off error" } })
    fireEvent.change(screen.getByLabelText("Effect on profit"), { target: { value: "-30000" } })
    fireEvent.click(screen.getByText("Add misstatement"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(B, { description: "Cut-off error", kind: "FACTUAL", caption: null, accountCode: null, profitEffect: -30000, netAssetsEffect: null, sampleId: null }))
  })

  it("will not resolve without management's response", async () => {
    api.get.mockImplementation(() => ok(ov([row()], { identified: 1 })))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<MisstatementSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Resolve MIS-001"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Management's response"), { target: { value: "Considered immaterial" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/m1/resolve`, { status: "UNADJUSTED", response: "Considered immaterial" }))
  })

  it("sets the uncorrected total beside materiality, without concluding", async () => {
    api.get.mockImplementation(() => ok(ov([row({ status: "UNADJUSTED", response: "No" })], { unadjusted: 1, unadjustedProfitNet: -30000, unadjustedProfitGross: 30000, unadjustedNetAssetsNet: -30000, unadjustedNetAssetsGross: 30000, unadjustedAggregate: 30000 })))
    wrap(<MisstatementSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/below overall materiality \(100,000.00\)|below overall materiality \(100 000,00\)/)
    expect(screen.getByText(/Management's response: No/)).toBeTruthy()
    expect(screen.getByText("Reopen MIS-001")).toBeTruthy()
    expect(screen.queryByText("Resolve MIS-001")).toBeNull()
  })

  it("reopens only with a reason", async () => {
    api.get.mockImplementation(() => ok(ov([row({ status: "ADJUSTED", response: "Fixed" })], { adjusted: 1 })))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<MisstatementSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Reopen MIS-001"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason for reopening"), { target: { value: "Entry reversed" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/m1/reopen`, { reason: "Entry reversed" }))
  })

  it("has no controls on a closed engagement", async () => {
    api.get.mockImplementation(() => ok(ov([row()], { identified: 1 })))
    wrap(<MisstatementSection id="e1" status="CLOSED" manage />)
    await screen.findByText("Cut-off error")
    expect(screen.queryByText("Resolve MIS-001")).toBeNull()
    expect(screen.queryByText("Add misstatement")).toBeNull()
    expect(screen.getByText("History of MIS-001")).toBeTruthy()
  })
})
