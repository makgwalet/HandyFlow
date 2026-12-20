import { afterEach, describe, expect, it, vi } from "vitest"
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { MemoryRouter } from "react-router-dom"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import ClaimsTab from "./ClaimsTab"
import { CLAIM_STAGES, claimProblem, claimStage, emptyClaim, emptyStep, netSettlement, stepFields, stepProblem, stepRequest } from "./insurance.logic"

const get = vi.fn(), post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), delete: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: () => true }))

afterEach(() => { cleanup(); get.mockReset(); post.mockReset() })

const SUMMARY = { id: "c1", claimNumber: "CLM-2026-0001", status: "SUBMITTED", incidentType: "THEFT", incidentDate: "2026-12-01", policyId: "p1", policyNumber: "POL-9", insurerName: "Santam", insurerReference: null, estimatedLoss: 5000, submittedAmount: 4800, reserve: 4800, attention: "NONE", assetNames: "Laptop" }
const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter><ClaimsTab /></MemoryRouter></QueryClientProvider>)

describe("claim logic", () => {
  const base = { insurerReference: null, submittedAmount: null, approvedAmount: null }
  it("places each status on the tracker", () => {
    expect(claimStage("REPORTED")).toBe(0)
    expect(claimStage("SETTLED")).toBe(8)
    expect(claimStage("CLOSED")).toBe(CLAIM_STAGES.length - 1)
    expect(claimStage("WITHDRAWN")).toBe(-1)
  })
  it("asks only for what each step needs", () => {
    expect(stepFields("SUBMITTED")).toContain("submittedAmount")
    expect(stepFields("REJECTED")).toEqual(["decisionOn", "reason"])
  })
  it("refuses steps with missing facts", () => {
    expect(stepProblem("SUBMITTED", emptyStep(), base)).toMatch(/amount claimed/i)
    expect(stepProblem("ACKNOWLEDGED", emptyStep(), base)).toMatch(/reference/i)
    expect(stepProblem("ACKNOWLEDGED", emptyStep(), { ...base, insurerReference: "X1" })).toBeNull()
    expect(stepProblem("REJECTED", emptyStep(), base)).toMatch(/reason/i)
    expect(stepProblem("SETTLED", emptyStep(), base)).toMatch(/approval/i)
    expect(stepProblem("SETTLED", emptyStep(), { ...base, approvedAmount: 100 })).toBeNull()
  })
  it("a partial approval must be below the amount claimed", () => {
    const f = { ...emptyStep(), approvedAmount: "5000", reason: "wear" }
    expect(stepProblem("PARTIALLY_APPROVED", f, { ...base, submittedAmount: 5000 })).toMatch(/less than/i)
    expect(stepProblem("PARTIALLY_APPROVED", { ...f, approvedAmount: "4000" }, { ...base, submittedAmount: 5000 })).toBeNull()
  })
  it("works out what the insurer pays", () => {
    expect(netSettlement(4000, 500)).toBe(3500)
    expect(netSettlement(300, 500)).toBe(0)
    expect(netSettlement(null, null)).toBe(0)
  })
  it("sends empty boxes as null", () => {
    const r = stepRequest("SUBMITTED", { ...emptyStep(), submittedAmount: "4800" })
    expect(r.submittedAmount).toBe(4800); expect(r.insurerReference).toBeNull()
  })
  it("checks the report form", () => {
    expect(claimProblem(emptyClaim())).toMatch(/policy/i)
    const ok = { ...emptyClaim("p1"), incidentDate: "2026-12-01", description: "Stolen" }
    expect(claimProblem(ok, new Date(2026, 11, 20))).toBeNull()
    expect(claimProblem({ ...ok, incidentDate: "2027-01-01" }, new Date(2026, 11, 20))).toMatch(/future/i)
    expect(claimProblem({ ...ok, description: " " })).toMatch(/what happened/i)
    expect(claimProblem({ ...ok, notifyBy: "2026-11-01" })).toMatch(/notify/i)
  })
})

describe("ClaimsTab", () => {
  it("lists claims with their status and amounts", async () => {
    get.mockImplementation(async (url: string) => url.endsWith("/totals") ? { data: { data: { openClaims: 1, openReserve: 4800, needAttention: 0 } } } : { data: { data: [SUMMARY] } })
    wrap()
    expect(await screen.findByText("CLM-2026-0001")).toBeTruthy()
    expect(screen.getByText("Submitted")).toBeTruthy()
    expect(await screen.findByText(/1 open/)).toBeTruthy()
  })
  it("shows an empty message", async () => {
    get.mockImplementation(async (url: string) => url.endsWith("/totals") ? { data: { data: { openClaims: 0, openReserve: 0, needAttention: 0 } } } : { data: { data: [] } })
    wrap()
    expect(await screen.findByText("No open claims.")).toBeTruthy()
  })
  it("opens the report form and refuses a blank one", async () => {
    get.mockImplementation(async (url: string) => url.endsWith("/totals") ? { data: { data: { openClaims: 0, openReserve: 0, needAttention: 0 } } } : url.includes("/policies") ? { data: { data: { content: [] } } } : { data: { data: [] } })
    wrap()
    await userEvent.click(await screen.findByText("Report a claim"))
    await userEvent.click(await screen.findByRole("button", { name: "Report claim" }))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/choose the policy/i))
    expect(post).not.toHaveBeenCalled()
  })
})
