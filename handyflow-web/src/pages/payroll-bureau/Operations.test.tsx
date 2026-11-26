// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"

const getStaff = vi.fn(), getServiceTerms = vi.fn(), getOnboarding = vi.fn(), getClientSla = vi.fn()
const getInputQueue = vi.fn().mockResolvedValue([])
const assignClient = vi.fn(), setClientSla = vi.fn(), activateClient = vi.fn(), getWorkload = vi.fn()
vi.mock("../../api/payrollBureau.api", () => ({
  payrollBureauApi: {
    getStaff: (...a: unknown[]) => getStaff(...a), getServiceTerms: (...a: unknown[]) => getServiceTerms(...a),
    getOnboarding: (...a: unknown[]) => getOnboarding(...a), getClientSla: (...a: unknown[]) => getClientSla(...a),
    assignClient: (...a: unknown[]) => assignClient(...a), setClientSla: (...a: unknown[]) => setClientSla(...a),
    activateClient: (...a: unknown[]) => activateClient(...a), getInputQueue: () => getInputQueue(), getWorkload: (...a: unknown[]) => getWorkload(...a),
  },
}))
import { ServiceTab, BureauWorkloadPage } from "./Operations"
import type { PayClient } from "../../types/payrollBureau.types"

const client = { id: "cl1", tradingName: "Acme" } as PayClient
const terms = (o = {}) => ({ clientId: "cl1", consultantUserId: null, consultantName: null, reviewerUserId: null, reviewerName: null,
  servicePackage: null, inputsDays: null, reviewDays: 3, approvalDays: null, status: "ACTIVE", onboarding: true, activatedAt: null, onboardingNote: null, ...o })
const steps = (done: boolean) => [
  { key: "PAYE", label: "PAYE reference", required: true, done, hint: "Needed for the EMP201." },
  { key: "SDL", label: "SDL reference", required: false, done: false, hint: "Leave empty if exempt." },
]

beforeEach(() => {
  [getStaff, getServiceTerms, getOnboarding, getClientSla, assignClient, setClientSla, activateClient, getWorkload].forEach(f => f.mockReset())
  getStaff.mockResolvedValue([{ userId: "u1", name: "Thandi Nkosi", email: null }, { userId: "u2", name: "Pieter Botha", email: null }])
  getServiceTerms.mockResolvedValue(terms())
  getOnboarding.mockResolvedValue({ clientId: "cl1", onboarding: true, complete: false, summary: "0 of 1 required steps done", steps: steps(false) })
  getClientSla.mockResolvedValue({ clientId: "cl1", clientName: "Acme", servicePackage: null, runs: [
    { runId: "r1", runNumber: "PR-1", payDate: "2026-12-25", runStatus: "DRAFT", inputs: "NOT_SET", review: "BREACHED", approval: "NOT_APPLICABLE", reviewCutoff: "2026-12-22", approvalCutoff: null }] })
})
afterEach(cleanup)

describe("ServiceTab", () => {
  it("shows the checklist, the people pickers and the SLA status of runs", async () => {
    render(<ServiceTab client={client} onChanged={() => {}} />)
    expect(await screen.findByText("PAYE reference")).toBeTruthy()
    expect(screen.getByText("0 of 1 required steps done")).toBeTruthy()
    expect(screen.getByText("Breached")).toBeTruthy()
    expect(screen.getByDisplayValue("3")).toBeTruthy()
  })
  it("will not save the same person as consultant and reviewer", async () => {
    render(<ServiceTab client={client} onChanged={() => {}} />)
    await screen.findByText("PAYE reference")
    fireEvent.change(screen.getByLabelText("Consultant"), { target: { value: "u1" } })
    fireEvent.change(screen.getByLabelText("Reviewer"), { target: { value: "u1" } })
    expect(screen.getByText("The consultant and the reviewer must be different people.")).toBeTruthy()
    expect((screen.getByText("Save assignment") as HTMLButtonElement).disabled).toBe(true)
  })
  it("saves an assignment", async () => {
    assignClient.mockResolvedValue(terms())
    const changed = vi.fn()
    render(<ServiceTab client={client} onChanged={changed} />)
    await screen.findByText("PAYE reference")
    fireEvent.change(screen.getByLabelText("Consultant"), { target: { value: "u1" } })
    fireEvent.change(screen.getByLabelText("Reviewer"), { target: { value: "u2" } })
    fireEvent.click(screen.getByText("Save assignment"))
    await waitFor(() => expect(assignClient).toHaveBeenCalledWith("cl1", "u1", "u2"))
    await waitFor(() => expect(changed).toHaveBeenCalled())
  })
  it("rejects days outside 0 to 60", async () => {
    render(<ServiceTab client={client} onChanged={() => {}} />)
    await screen.findByText("PAYE reference")
    fireEvent.change(screen.getByLabelText("Inputs received"), { target: { value: "99" } })
    expect(screen.getByText("Days must be whole numbers from 0 to 60.")).toBeTruthy()
    expect((screen.getByText("Save service level") as HTMLButtonElement).disabled).toBe(true)
  })
  it("saves the service level", async () => {
    setClientSla.mockResolvedValue(terms())
    render(<ServiceTab client={client} onChanged={() => {}} />)
    await screen.findByText("PAYE reference")
    fireEvent.change(screen.getByLabelText("Inputs received"), { target: { value: "5" } })
    fireEvent.click(screen.getByText("Save service level"))
    await waitFor(() => expect(setClientSla).toHaveBeenCalledWith("cl1", { servicePackage: null, inputsDays: 5, reviewDays: 3, approvalDays: null }))
  })
  it("asks for a reason before activating with steps missing", async () => {
    activateClient.mockResolvedValue({ clientId: "cl1", onboarding: false, complete: false, summary: "", steps: steps(false) })
    render(<ServiceTab client={client} onChanged={() => {}} />)
    await screen.findByText("PAYE reference")
    fireEvent.click(screen.getByText("Activate client"))
    expect(activateClient).not.toHaveBeenCalled()
    const go = screen.getByText("Activate anyway") as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason for activating early"), { target: { value: "Client starts Monday" } })
    fireEvent.click(screen.getByText("Activate anyway"))
    await waitFor(() => expect(activateClient).toHaveBeenCalledWith("cl1", true, "Client starts Monday"))
  })
  it("activates straight away when the checklist is complete", async () => {
    getOnboarding.mockResolvedValue({ clientId: "cl1", onboarding: true, complete: true, summary: "1 of 1 required steps done", steps: steps(true) })
    activateClient.mockResolvedValue({ clientId: "cl1", onboarding: false, complete: true, summary: "", steps: steps(true) })
    render(<ServiceTab client={client} onChanged={() => {}} />)
    await screen.findByText("PAYE reference")
    fireEvent.click(screen.getByText("Activate client"))
    await waitFor(() => expect(activateClient).toHaveBeenCalledWith("cl1", false, null))
  })
})

describe("BureauWorkloadPage", () => {
  it("lists consultants and the missed cut-offs", async () => {
    getWorkload.mockResolvedValue({ today: "2026-12-20", unassignedClients: 2, onboardingClients: 1,
      consultants: [{ userId: "u1", name: "Thandi Nkosi", clients: 4, employees: 60, openRuns: 3, slaBreaches: 1, overdueDeadlines: 0, onboardingClients: 1 }],
      breaches: [{ clientId: "cl1", clientName: "Acme", consultantName: "Thandi Nkosi", runId: "r1", runNumber: "PR-1", payDate: "2026-12-25", step: "Bureau review", cutoff: "2026-12-22" }] })
    const go = vi.fn()
    render(<BureauWorkloadPage go={go} />)
    expect((await screen.findAllByText("Thandi Nkosi")).length).toBe(2)
    expect(screen.getByText(/2 client\(s\) have no consultant/)).toBeTruthy()
    expect(screen.getByText("Bureau review")).toBeTruthy()
    fireEvent.click(screen.getByText("Open"))
    expect(go).toHaveBeenCalledWith("clients", "cl1", "payruns")
  })
  it("says so when nobody is assigned yet", async () => {
    getWorkload.mockResolvedValue({ today: "2026-12-20", unassignedClients: 0, onboardingClients: 0, consultants: [], breaches: [] })
    render(<BureauWorkloadPage go={() => {}} />)
    expect(await screen.findByText(/No clients are assigned to a consultant yet/)).toBeTruthy()
    expect(screen.getByText(/No missed cut-offs/)).toBeTruthy()
  })
})
