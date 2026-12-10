// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { ComponentSection } from "./EngagementComponents"
import { componentProblem } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1/components"
const comp = (o: any = {}) => ({ id: "c1", ref: "COMP-01", name: "Sub A", kind: "EXTERNAL", linkedEngagementId: null, linkedReference: null, linkedStatus: null, linkedReportIssued: null, auditorName: "Other LLP",
  scope: "FULL_SCOPE", componentMateriality: null, note: null, status: "ACTIVE", withdrawnReason: null, instructionText: null, instructedOn: null, responseReceivedOn: null, responseNote: null, ...o })
const wire = (components: any[], mat: number | null = null) => api.get.mockImplementation((u: string) => u.endsWith("/components") ? ok({ components, groupOverallMateriality: mat }) : ok([{ id: "e1", reference: "AUD-001", name: "Group" }, { id: "e2", reference: "AUD-002", name: "Sub A engagement" }]))

describe("componentProblem", () => {
  it("checks the entry for each kind", () => {
    expect(componentProblem("", "EXTERNAL", "", "X", "")).toMatch(/name/)
    expect(componentProblem("A", "INTERNAL", "", "", "")).toMatch(/engagement/)
    expect(componentProblem("A", "EXTERNAL", "", " ", "")).toMatch(/auditor/)
    expect(componentProblem("A", "EXTERNAL", "", "X", "-5")).toMatch(/zero or more/)
    expect(componentProblem("A", "EXTERNAL", "", "X", "100")).toBeNull()
  })
})

describe("ComponentSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("adds an outside component auditor", async () => {
    wire([])
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<ComponentSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/No components/)
    fireEvent.change(screen.getByLabelText("Component name"), { target: { value: "Sub B" } })
    fireEvent.change(screen.getByLabelText("Component kind"), { target: { value: "EXTERNAL" } })
    fireEvent.change(screen.getByLabelText("Component auditor"), { target: { value: "Other LLP" } })
    fireEvent.change(screen.getByLabelText("Component scope"), { target: { value: "SPECIFIED_PROCEDURES" } })
    fireEvent.click(screen.getByText("Add component"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(B, { name: "Sub B", kind: "EXTERNAL", linkedEngagementId: null, auditorName: "Other LLP", scope: "SPECIFIED_PROCEDURES", componentMateriality: null, note: null }))
  })

  it("links the firm's own engagement, never the group itself", async () => {
    wire([])
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<ComponentSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/No components/)
    const choose = await screen.findByLabelText("Firm engagement") as HTMLSelectElement
    await waitFor(() => expect(Array.from(choose.options).map(o => o.value)).toEqual(["", "e2"]))
    fireEvent.change(screen.getByLabelText("Component name"), { target: { value: "Sub A" } })
    expect((screen.getByText("Add component") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(choose, { target: { value: "e2" } })
    fireEvent.click(screen.getByText("Add component"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(B, expect.objectContaining({ kind: "INTERNAL", linkedEngagementId: "e2", auditorName: null })))
  })

  it("instructs, then records the response, then offers nothing more", async () => {
    wire([comp()])
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<ComponentSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Instruct COMP-01"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Date sent"), { target: { value: "2026-12-01" } })
    fireEvent.change(screen.getByLabelText("Instruction"), { target: { value: "Perform the procedures" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/c1/instruct`, { text: "Perform the procedures", instructedOn: "2026-12-01" }))
    cleanup()
    wire([comp({ instructedOn: "2026-12-01", instructionText: "Perform the procedures", responseReceivedOn: "2026-12-05", responseNote: "Pack received" })])
    wrap(<ComponentSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/Response received 2026-12-05/)
    expect(screen.queryByText("Instruct COMP-01")).toBeNull()
    expect(screen.queryByText("Edit COMP-01")).toBeNull()
    expect(screen.queryByText("Record response from COMP-01")).toBeNull()
  })

  it("sets component materiality beside the group's, and withdraws with a reason", async () => {
    wire([comp({ componentMateriality: 120000 })], 100000)
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<ComponentSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/at or above the group's approved overall materiality/)
    fireEvent.click(screen.getByText("Withdraw COMP-01"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason for withdrawing"), { target: { value: "Out of scope" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/c1/withdraw`, { reason: "Out of scope" }))
  })

  it("has no controls on a closed engagement", async () => {
    wire([comp()])
    wrap(<ComponentSection id="e1" status="COMPLETED" manage />)
    await screen.findByText(/Sub A/)
    expect(screen.queryByText("Instruct COMP-01")).toBeNull()
    expect(screen.queryByText("Add component")).toBeNull()
  })
})
