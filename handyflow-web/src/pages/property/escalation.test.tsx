// Escalation plans and the arrears hand-over (PR-24).
import { describe, it, expect, vi, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const calls: { m: string; url: string; body?: unknown }[] = []
vi.mock("../../api/client", () => ({ apiClient: {
  get: vi.fn(async (url: string) => {
    if (url.endsWith("/escalation-plan")) return { status: 200, data: { data: { kind: "FIXED", fixedRate: 8, cpiMargin: 0, cpiCap: null, steps: [], upcoming: [{ effectiveFrom: "2027-03-01", newRent: 10800 }] } } }
    if (url.endsWith("/cpi-rates")) return { status: 200, data: { data: [{ year: 2027, percent: 5.2, note: null }] } }
    if (url.endsWith("/pack")) return { status: 200, data: { data: { lessee: "A Dube", unit: "Block A / 3", overdue: 12000, daysOverdue: 62, noticesSent: ["2026-11-01 · LETTER"], reminders: [] } } }
    return { status: 200, data: { data: [] } }
  }),
  put: vi.fn(async (url: string, body: unknown) => { calls.push({ m: "PUT", url, body }); return { status: 200, data: { data: {} } } }),
  post: vi.fn(async (url: string, body: unknown) => { calls.push({ m: "POST", url, body }); return { status: 200, data: { data: {} } } }),
} }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
import EscalationPlanPanel from "./EscalationPlanPanel"
import HandoverPanel from "./HandoverPanel"
afterEach(() => { cleanup(); calls.length = 0 })
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

describe("escalation plan", () => {
  it("shows the next increases and saves a stepped plan", async () => {
    wrap(<EscalationPlanPanel leaseId="l1" />)
    expect(await screen.findByText(/Next increases/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Increase type"), { target: { value: "STEPPED" } })
    fireEvent.change(await screen.findByLabelText("Steps"), { target: { value: "6, 7, 8" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(calls.length).toBe(1))
    expect(calls[0].body).toEqual({ kind: "STEPPED", cpiMargin: null, cpiCap: null, steps: [{ anniversary: 1, percent: 6 }, { anniversary: 2, percent: 7 }, { anniversary: 3, percent: 8 }] })
  })
  it("saves a CPI figure", async () => {
    wrap(<EscalationPlanPanel leaseId="l1" />)
    await screen.findByLabelText("Increase type")
    fireEvent.change(screen.getByLabelText("Increase type"), { target: { value: "CPI" } })
    fireEvent.change(await screen.findByLabelText("CPI percent"), { target: { value: "5.5" } })
    fireEvent.click(screen.getByText("Save CPI"))
    await waitFor(() => expect(calls.length).toBe(1))
    expect(calls[0].url).toContain("/cpi-rates")
  })
})

describe("hand-over", () => {
  it("shows the pack and needs a name before handing over", async () => {
    wrap(<HandoverPanel leaseId="l1" />)
    fireEvent.click(await screen.findByText("Hand over for collection"))
    expect(await screen.findByText(/62 days/)).toBeTruthy()
    const btn = screen.getByText("Hand over") as HTMLButtonElement
    expect(btn.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Handed to"), { target: { value: "Smith Attorneys" } })
    fireEvent.click(screen.getByText("Hand over"))
    await waitFor(() => expect(calls.length).toBe(1))
    expect(calls[0].body).toEqual({ handedTo: "Smith Attorneys", reference: "", note: "" })
  })
})
