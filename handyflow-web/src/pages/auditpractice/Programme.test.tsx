// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { ProgrammeSection } from "./EngagementPlanning"
import { progressLabel, stepProblem } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1"
const step = (o: any = {}) => ({ id: "s1", seq: 1, title: "Agree to ledger", objective: null, assertion: "ACCURACY", testType: null, riskId: null, riskArea: null, status: "NOT_STARTED", conclusion: null, naReason: null, ...o })
const overview = (o: any = {}) => ({ programmes: [{ id: "p1", name: "Revenue", version: 1, steps: [step(), step({ id: "s2", seq: 2, title: "Cut-off", status: "DONE", conclusion: "No exceptions" })] }], uncoveredRisks: [], ...o })
function wire(ov: any) {
  api.get.mockImplementation((u: string) => u.endsWith("/programmes") ? ok(ov) : u.endsWith("/risks") ? ok([{ id: "r1", area: "Revenue" }]) : ok([{ id: "m1", kind: "PROGRAMME", name: "Inventory", publishedVersion: 3 }, { id: "m2", kind: "WORKPAPER", name: "Lead", publishedVersion: 1 }, { id: "m3", kind: "PROGRAMME", name: "Draft only", publishedVersion: null }]))
  api.post.mockResolvedValue({ data: {} }); api.put.mockResolvedValue({ data: {} }); api.delete.mockResolvedValue({ data: {} })
}

describe("programme helpers", () => {
  it("needs a conclusion for done and a reason for not applicable", () => {
    expect(stepProblem("DONE", " ", "")).toMatch(/conclusion/)
    expect(stepProblem("NOT_APPLICABLE", "", "")).toMatch(/why/)
    expect(stepProblem("IN_PROGRESS", "", "")).toBeNull()
  })
  it("counts progress without the steps that do not apply", () => {
    expect(progressLabel([{ status: "DONE" }, { status: "NOT_STARTED" }, { status: "NOT_APPLICABLE" }])).toBe("1 of 2 done")
  })
})

describe("ProgrammeSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("offers only published programmes and adds the chosen one", async () => {
    wire({ programmes: [], uncoveredRisks: [] })
    wrap(<ProgrammeSection id="e1" status="PLANNING" manage />)
    expect(await screen.findByText("No programme added yet.")).toBeTruthy()
    await screen.findByText("Inventory (version 3)")
    expect(screen.queryByText(/Lead/)).toBeNull()
    expect(screen.queryByText(/Draft only/)).toBeNull()
    fireEvent.change(screen.getByLabelText("Programme to add"), { target: { value: "m1" } })
    fireEvent.click(screen.getByText("Add programme"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/programmes`, { templateId: "m1" }))
  })

  it("shows progress and uncovered risks, and updates a step with its conclusion and risk", async () => {
    wire(overview({ uncoveredRisks: [{ riskId: "r9", area: "Inventory", finalLevel: "HIGH", significant: false }] }))
    wrap(<ProgrammeSection id="e1" status="FIELDWORK" manage />)
    expect(await screen.findByText(/1 of 2 done/)).toBeTruthy()
    expect(screen.getByText(/no programme step: Inventory/)).toBeTruthy()
    fireEvent.click(screen.getByText("Update step 1"))
    fireEvent.change(screen.getByLabelText("Step status"), { target: { value: "DONE" } })
    expect((screen.getByText("Save step") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Conclusion"), { target: { value: "Agreed" } })
    fireEvent.change(screen.getByLabelText("Linked risk"), { target: { value: "r1" } })
    fireEvent.click(screen.getByText("Save step"))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith(`${B}/programmes/steps/s1`, { status: "DONE", conclusion: "Agreed", naReason: null, riskId: "r1" }))
  })

  it("shows the server's refusal when removing a programme that has been worked on", async () => {
    wire(overview())
    wrap(<ProgrammeSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/1 of 2 done/)
    api.delete.mockRejectedValue({ response: { data: { message: "Work has started on this programme" } } })
    fireEvent.click(screen.getByText("Remove programme"))
    expect(await screen.findByText(/Work has started/)).toBeTruthy()
  })

  it("is read-only when the engagement is completed or the user cannot manage", async () => {
    wire(overview())
    wrap(<ProgrammeSection id="e1" status="COMPLETED" manage />)
    await screen.findByText(/1 of 2 done/)
    expect(screen.queryByText("Update step 1")).toBeNull()
    expect(screen.queryByLabelText("Programme to add")).toBeNull()
    cleanup()
    wrap(<ProgrammeSection id="e1" status="PLANNING" manage={false} />)
    await screen.findByText(/1 of 2 done/)
    expect(screen.queryByText("Remove programme")).toBeNull()
  })
})
