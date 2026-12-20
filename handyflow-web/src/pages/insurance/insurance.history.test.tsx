import { describe, it, expect, vi, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }))
import { apiClient } from "../../api/client"
import { PolicyHistory, RenewDialog, isDuplicate } from "./parts"
import { PolicyRedirect } from "./InsurancePage"

afterEach(() => { cleanup(); vi.clearAllMocks() })
const wrap = (ui: React.ReactNode, at = "/") => <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={[at]}>{ui}</MemoryRouter></QueryClientProvider>

describe("policy history", () => {
  it("shows who changed what, with the old and new value", async () => {
    ;(apiClient.get as any).mockResolvedValue({ data: [{ id: "1", eventType: "SUM_INSURED", summary: "Sum insured changed", oldValue: "500000", newValue: "300000", actorName: "Thandi M", createdAt: "2026-12-01T08:00:00Z" }] })
    render(wrap(<PolicyHistory url="/x/events" />))
    expect(await screen.findByText("Thandi M")).toBeTruthy()
    expect(screen.getByText(/Sum insured changed/)).toBeTruthy()
    expect(screen.getByText(/500000 → 300000/)).toBeTruthy()
  })
  it("says so when nothing has changed", async () => {
    ;(apiClient.get as any).mockResolvedValue({ data: [] })
    render(wrap(<PolicyHistory url="/y/events" />))
    expect(await screen.findByText("No changes recorded yet.")).toBeTruthy()
  })
})

describe("same insurer and number twice", () => {
  const conflict = { response: { status: 409, data: { message: "A policy numbered P1 from Santam is already on file. Save it anyway?" } } }
  it("recognises the server's warning, and nothing else", () => {
    expect(isDuplicate(conflict)).toBe(true)
    expect(isDuplicate({ response: { status: 409, data: { message: "Policy is RENEWED" } } })).toBe(false)
    expect(isDuplicate({ response: { status: 400, data: { message: "already on file" } } })).toBe(false)
  })
  it("renew: first press is refused, the button then says 'Renew anyway' and resends with the go-ahead", async () => {
    const onSubmit = vi.fn().mockRejectedValueOnce(conflict).mockResolvedValueOnce({})
    render(wrap(<RenewDialog policy={{ policyNumber: "P0", expiryDate: "2027-01-31", sumInsured: 1000, premiumAmount: 50 }} onSubmit={onSubmit} onClose={() => {}} />))
    fireEvent.change(screen.getByRole("textbox"), { target: { value: "P1" } })
    fireEvent.click(screen.getByText("Renew policy"))
    expect(await screen.findByText("Renew anyway")).toBeTruthy()
    fireEvent.click(screen.getByText("Renew anyway"))
    await waitFor(() => expect(onSubmit).toHaveBeenCalledTimes(2))
    expect(onSubmit.mock.calls[0][0].allowDuplicate).toBeUndefined()
    expect(onSubmit.mock.calls[1][0].allowDuplicate).toBe(true)
  })
})

describe("alert links", () => {
  it("/insurance/policies/{id} opens the list with that policy", async () => {
    const Where = () => { const l = useLocation(); return <div>at {l.pathname}{l.search}</div> }
    render(wrap(<Routes><Route path="/insurance/policies/:policyId" element={<PolicyRedirect />} /><Route path="*" element={<Where />} /></Routes>, "/insurance/policies/abc-123"))
    expect(await screen.findByText("at /insurance/policies?open=abc-123")).toBeTruthy()
  })
})
