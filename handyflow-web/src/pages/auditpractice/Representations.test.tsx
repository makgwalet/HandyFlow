// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { RepresentationSection } from "./EngagementRepresentations"
import { repReceivedProblem } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1/representations"
const rep = (o: any = {}) => ({ id: "r1", version: 1, body: "Firm wording", status: "DRAFT", requestedOn: null, signedOn: null, signedByName: null, signedByTitle: null, signedReference: null, declinedReason: null, ...o })

describe("repReceivedProblem", () => {
  it("needs a signer, a date, and not before it was sent", () => {
    expect(repReceivedProblem("2026-12-10", " ", null)).toMatch(/who signed/)
    expect(repReceivedProblem("", "A", null)).toMatch(/date/)
    expect(repReceivedProblem("2026-12-01", "A", "2026-12-05")).toMatch(/before/)
    expect(repReceivedProblem("2026-12-10", "A", "2026-12-05")).toBeNull()
  })
})

describe("RepresentationSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("saves the firm's own wording as a draft", async () => {
    api.get.mockImplementation(() => ok([]))
    api.post.mockResolvedValue({ data: { data: [] } })
    wrap(<RepresentationSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText("No representation letter yet.")
    expect((screen.getByText("Save as draft") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Letter text"), { target: { value: "Our wording" } })
    fireEvent.click(screen.getByText("Save as draft"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(B, { body: "Our wording" }))
  })

  it("marks a draft as sent with a date", async () => {
    api.get.mockImplementation(() => ok([rep()]))
    api.post.mockResolvedValue({ data: { data: [] } })
    wrap(<RepresentationSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Mark version 1 as sent"))
    fireEvent.change(screen.getByLabelText("Date sent"), { target: { value: "2026-12-08" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/r1/request`, { requestedOn: "2026-12-08" }))
  })

  it("records management's signature only with a signer", async () => {
    api.get.mockImplementation(() => ok([rep({ status: "REQUESTED", requestedOn: "2026-12-01" })]))
    api.post.mockResolvedValue({ data: { data: [] } })
    wrap(<RepresentationSection id="e1" status="REPORTING" manage />)
    fireEvent.click(await screen.findByText("Record version 1 signed"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Date signed"), { target: { value: "2026-12-09" } })
    fireEvent.change(screen.getByLabelText("Signed by"), { target: { value: "A Client" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/r1/received`, { signedOn: "2026-12-09", signedByName: "A Client", signedByTitle: null, signedReference: null }))
  })

  it("records a refusal with what management said", async () => {
    api.get.mockImplementation(() => ok([rep({ status: "REQUESTED", requestedOn: "2026-12-01" })]))
    api.post.mockResolvedValue({ data: { data: [] } })
    wrap(<RepresentationSection id="e1" status="REPORTING" manage />)
    fireEvent.click(await screen.findByText("Record version 1 declined"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("What management said"), { target: { value: "Will not sign" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/r1/declined`, { reason: "Will not sign" }))
  })

  it("has no controls once answered, or on a closed engagement", async () => {
    api.get.mockImplementation(() => ok([rep({ status: "RECEIVED", requestedOn: "2026-12-01", signedOn: "2026-12-09", signedByName: "A Client" })]))
    wrap(<RepresentationSection id="e1" status="REPORTING" manage />)
    await screen.findByText(/signed 2026-12-09 by A Client/)
    expect(screen.queryByText("Edit version 1")).toBeNull()
    expect(screen.queryByText("Record version 1 signed")).toBeNull()
    cleanup()
    api.get.mockImplementation(() => ok([rep()]))
    wrap(<RepresentationSection id="e1" status="CLOSED" manage />)
    await screen.findByText("Firm wording")
    expect(screen.queryByText("Edit version 1")).toBeNull()
  })
})
