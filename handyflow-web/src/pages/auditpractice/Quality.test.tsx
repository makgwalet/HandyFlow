// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import QualityTab from "./QualityTab"
import { qmCheckProblem } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
const perm = vi.hoisted(() => ({ manage: true }))
vi.mock("../../api/client", () => ({ apiClient: api }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perm.manage && p === "AUDITPRACTICE_MANAGE" }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/quality"
const resp = (o: any = {}) => ({ id: "s1", ref: "QR-01.1", description: "Roster review", ownerName: null, status: "ACTIVE", lastCheck: null, ...o })
const risk = (o: any = {}) => ({ id: "r1", ref: "QR-01", area: "RESOURCES", description: "Too few reviewers", status: "ACTIVE", responses: [resp()], ...o })
const ov = (o: any = {}) => ({ risks: [risk()], deficiencies: [], recent: [], ...o })

describe("qmCheckProblem", () => {
  it("needs a date, and a note when issues are noted", () => {
    expect(qmCheckProblem("NO_ISSUES", "", "")).toMatch(/date/)
    expect(qmCheckProblem("ISSUES_NOTED", " ", "2026-12-10")).toMatch(/issues/)
    expect(qmCheckProblem("NO_ISSUES", "", "2026-12-10")).toBeNull()
  })
})

describe("QualityTab", () => {
  beforeEach(() => { Object.values(api).forEach(m => m.mockReset()); perm.manage = true })
  afterEach(() => cleanup())

  it("adds a firm-written risk with an area label", async () => {
    api.get.mockImplementation(() => ok(ov({ risks: [] })))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<QualityTab />)
    await screen.findByText("No quality risks recorded yet.")
    fireEvent.change(screen.getByLabelText("Area"), { target: { value: "RESOURCES" } })
    fireEvent.change(screen.getByLabelText("Quality risk"), { target: { value: "Too few reviewers" } })
    fireEvent.click(screen.getByText("Add risk"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/risks`, { area: "RESOURCES", description: "Too few reviewers" }))
  })

  it("records a check, needing a note when issues are noted", async () => {
    api.get.mockImplementation(() => ok(ov()))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<QualityTab />)
    fireEvent.click(await screen.findByText("Record check on QR-01.1"))
    fireEvent.change(screen.getByLabelText("Date of the check"), { target: { value: "2026-12-10" } })
    fireEvent.change(screen.getByLabelText("Result"), { target: { value: "ISSUES_NOTED" } })
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Check note"), { target: { value: "Two late files" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/responses/s1/checks`, { checkedOn: "2026-12-10", result: "ISSUES_NOTED", note: "Two late files" }))
  })

  it("takes a deficiency through remediation to closing, each with a note", async () => {
    api.get.mockImplementation(() => ok(ov({ risks: [], deficiencies: [{ id: "d1", ref: "QD-01", riskRef: null, responseRef: null, description: "Late sign-offs", status: "OPEN", plan: null, closingNote: null, closedOn: null }] })))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<QualityTab />)
    fireEvent.click(await screen.findByText("Start remediation of QD-01"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Remediation plan"), { target: { value: "Reminders" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/deficiencies/d1/remediate`, { text: "Reminders" }))
  })

  it("is read-only without manage rights and says nothing is certified", async () => {
    perm.manage = false
    api.get.mockImplementation(() => ok(ov()))
    wrap(<QualityTab />)
    await screen.findByText("Too few reviewers")
    expect(screen.queryByText("Add risk")).toBeNull()
    expect(screen.queryByText("Record check on QR-01.1")).toBeNull()
    expect(screen.getByText(/does not say the firm meets any standard/)).toBeTruthy()
  })
})
