import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterEach, describe, expect, it, vi } from "vitest"
import { BrokerPortalPage } from "./BrokerPortalPage"
import { brokerLinkProblem, brokerLinkRequest, brokerLinkUrl, brokerNoteProblem } from "./insurance.logic"

const get = vi.fn(), post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: vi.fn(), delete: vi.fn() } }))
vi.mock("../../store/toast.store", () => ({ toast: { success: vi.fn(), error: vi.fn() } }))
afterEach(() => { cleanup(); get.mockReset(); post.mockReset() })

const overview = (canWrite: boolean) => ({ data: { data: {
  info: { label: "Marsh", canWrite, expiresAt: "2027-01-19T00:00:00Z", policyDocTypes: ["SCHEDULE", "OTHER"], claimDocTypes: ["PHOTO", "OTHER"] },
  policies: [{ id: "p1", policyNumber: "POL-1", insurerName: "Santam", lineOfBusiness: "MOTOR", assetReference: "CA 123", sumInsured: 100000, premiumAmount: 500, premiumFrequency: "MONTHLY", startDate: "2026-01-01", expiryDate: "2026-12-31", status: "ACTIVE" }],
  claims: [{ id: "c1", claimNumber: "CLM-1", status: "SUBMITTED", incidentType: "COLLISION", incidentDate: "2026-11-01", policyNumber: "POL-1", insurerName: "Santam", insurerReference: null, estimatedLoss: 1000 }],
  premiums: [{ id: "i1", policyNumber: "POL-1", insurerName: "Santam", dueDate: "2027-01-01", amount: 500, state: "UPCOMING", paidOn: null }],
} } })
const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={["/insurance-broker/tok"]}><Routes><Route path="/insurance-broker/:token" element={<BrokerPortalPage />} /></Routes></MemoryRouter></QueryClientProvider>)

describe("broker page", () => {
  it("shows a plain message for a dead link", async () => {
    get.mockRejectedValue({ response: { status: 404 } })
    wrap()
    expect(await screen.findByText("This link does not work any more")).toBeTruthy()
  })
  it("shows policies, and lets a writer add a claim note", async () => {
    get.mockImplementation(async (url: string) => url.endsWith("/documents") ? { data: { data: [] } } : overview(true))
    post.mockResolvedValue({ data: {} })
    wrap()
    expect(await screen.findByText("POL-1")).toBeTruthy()
    await userEvent.click(screen.getByText("Claims"))
    await userEvent.click(await screen.findByText("Open"))
    await userEvent.type(await screen.findByLabelText("Claim note"), "Assessor booked")
    await userEvent.click(screen.getByText("Add note"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/public/insurance-broker/tok/claims/c1/notes", { text: "Assessor booked" }))
  })
  it("hides adding for a view-only link", async () => {
    get.mockImplementation(async (url: string) => url.endsWith("/documents") ? { data: { data: [] } } : overview(false))
    wrap()
    await userEvent.click(await screen.findByText("Claims"))
    await userEvent.click(await screen.findByText("Open"))
    expect(screen.queryByLabelText("Claim note")).toBeNull()
    expect(screen.queryByLabelText("Choose a file")).toBeNull()
  })
})

describe("broker link logic", () => {
  it("checks the new link", () => {
    expect(brokerLinkProblem("", "")).toMatch(/name/)
    expect(brokerLinkProblem("Marsh", "bad")).toMatch(/email/)
    expect(brokerLinkProblem("Marsh", "")).toBeNull()
    expect(brokerLinkRequest(" Marsh ", "", "30", true, "")).toEqual({ label: "Marsh", brokerEmail: null, days: 30, canWrite: true, legalEntityId: null })
    expect(brokerLinkUrl("https://app.x.co/", "/insurance-broker/abc")).toBe("https://app.x.co/insurance-broker/abc")
    expect(brokerNoteProblem(" ")).toMatch(/Write/)
    expect(brokerNoteProblem("x".repeat(1001))).toMatch(/too long/)
    expect(brokerNoteProblem("ok")).toBeNull()
  })
})
