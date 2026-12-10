// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { SecurityIncidents, incidentProblem } from "./SecurityIncidents"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/security-incidents"
const inc = (o: any = {}) => ({ id: "i1", reference: "SI-0001", kind: "MALWARE", description: "Laptop infected", discoveredOn: "2026-12-01", occurredOn: null, personalInfo: "UNKNOWN", status: "ASSESSING",
  regulatorNotifiedOn: null, subjectsNotifiedOn: null, closingNote: null, prompt: "Whether personal information was involved is not yet recorded.", history: [{ action: "RECORDED", onDate: "2026-12-01", note: null, byName: "Thandi Nkosi", at: "2026-12-01T08:00:00Z" }], ...o })

describe("incidentProblem", () => {
  it("checks before sending", () => {
    expect(incidentProblem(" ", "2026-12-01", "")).toMatch(/Describe/)
    expect(incidentProblem("x", "", "")).toMatch(/discovered/)
    expect(incidentProblem("x", "2999-01-01", "")).toMatch(/future/)
    expect(incidentProblem("x", "2026-12-01", "2026-12-05")).toMatch(/after it was discovered/)
    expect(incidentProblem("x", "2026-12-01", "2026-11-30")).toBeNull()
  })
})

describe("SecurityIncidents", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("lists incidents with the plain prompt and who recorded them", async () => {
    api.get.mockImplementation(() => ok([inc()]))
    wrap(<SecurityIncidents />)
    await screen.findByText("Laptop infected")
    expect(screen.getByRole("status").textContent).toMatch(/not yet recorded/)
    expect(screen.getByText(/Recorded · by Thandi Nkosi/)).toBeTruthy()
    expect(screen.getByText(/Information Regulator told: not recorded/)).toBeTruthy()
  })

  it("records a new incident", async () => {
    api.get.mockImplementation(() => ok([]))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<SecurityIncidents />)
    await screen.findByText("No incidents recorded.")
    expect((screen.getByText("Record incident") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("What happened"), { target: { value: "Phone lost" } })
    fireEvent.change(screen.getByLabelText("Kind of incident"), { target: { value: "LOST_OR_STOLEN_DEVICE" } })
    fireEvent.change(screen.getByLabelText("Date discovered"), { target: { value: "2026-12-01" } })
    fireEvent.click(screen.getByText("Record incident"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(B, { kind: "LOST_OR_STOLEN_DEVICE", description: "Phone lost", discoveredOn: "2026-12-01", occurredOn: null, personalInfo: "UNKNOWN" }))
  })

  it("records that the Regulator was told, with a date", async () => {
    api.get.mockImplementation(() => ok([inc({ personalInfo: "YES", prompt: null })]))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<SecurityIncidents />)
    fireEvent.click(await screen.findByText("Record Regulator told: SI-0001"))
    fireEvent.change(screen.getByLabelText("Date told"), { target: { value: "2026-12-03" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/i1/notified`, { who: "REGULATOR", sentOn: "2026-12-03", note: null }))
  })

  it("will not close without saying how it was dealt with", async () => {
    api.get.mockImplementation(() => ok([inc()]))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<SecurityIncidents />)
    fireEvent.click(await screen.findByText("Close: SI-0001"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("How it was dealt with"), { target: { value: "Device wiped" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/i1/status`, { status: "CLOSED", note: "Device wiped" }))
  })

  it("offers no actions on a closed incident and assesses personal information once", async () => {
    api.get.mockImplementation(() => ok([inc({ status: "CLOSED", closingNote: "Done" })]))
    wrap(<SecurityIncidents />)
    await screen.findByText(/Closed: Done/)
    expect(screen.queryByText("Close: SI-0001")).toBeNull()
    cleanup()
    api.get.mockImplementation(() => ok([inc()]))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<SecurityIncidents />)
    fireEvent.click(await screen.findByText("No personal information: SI-0001"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/i1/assess`, { personalInfo: "NO" }))
  })
})
