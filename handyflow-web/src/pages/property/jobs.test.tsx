// Maintenance contractors, quotes and the owner's spending limit (PR-25).
import { describe, it, expect, vi, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const calls: { url: string; body?: unknown }[] = []
let jobs: unknown[] = []
vi.mock("../../api/client", () => ({ apiClient: {
  get: vi.fn(async (url: string) => {
    if (url.endsWith("/jobs")) return { status: 200, data: { data: jobs } }
    if (url.endsWith("/contractors")) return { status: 200, data: { data: [{ id: "c1", name: "Fix-It Plumbing", trade: "Plumber", email: null, phone: null, vatNumber: null, active: true }] } }
    if (url.endsWith("/spend-limit")) return { status: 200, data: { data: { limit: 2000 } } }
    return { status: 200, data: { data: [] } }
  }),
  put: vi.fn(async (url: string, body: unknown) => { calls.push({ url, body }); return { status: 200, data: { data: {} } } }),
  post: vi.fn(async (url: string, body: unknown) => { calls.push({ url, body }); return { status: 200, data: { data: jobs } } }),
} }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
import MaintenanceJobsPanel from "./MaintenanceJobsPanel"
import OwnerSpendLimit from "./OwnerSpendLimit"
afterEach(() => { cleanup(); calls.length = 0 })
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const job = (o: object) => ({ id: "j1", requestId: "r1", contractorId: "c1", contractor: "Fix-It Plumbing", status: "QUOTING", note: null, quoteExcl: null, quoteVat: null, finalExcl: null, finalVat: null, invoiceRef: null, rechargeTo: null, rechargedAt: null, needsHigherApproval: false, ownerLimit: 2000, ...o })

describe("maintenance jobs", () => {
  it("adds a contractor to the request", async () => {
    jobs = []
    wrap(<MaintenanceJobsPanel requestId="r1" />)
    await screen.findByText(/No contractor yet/)
    fireEvent.change(await screen.findByLabelText("Contractor"), { target: { value: "c1" } })
    fireEvent.click(screen.getByText("Add"))
    await waitFor(() => expect(calls.length).toBe(1))
    expect(calls[0].body).toEqual({ contractorId: "c1", note: "" })
  })
  it("sends the quote with VAT", async () => {
    jobs = [job({})]
    wrap(<MaintenanceJobsPanel requestId="r1" />)
    fireEvent.click(await screen.findByText("Enter quote"))
    fireEvent.change(screen.getByLabelText("Amount before VAT"), { target: { value: "1000" } })
    fireEvent.change(screen.getByLabelText("VAT"), { target: { value: "150" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(calls.length).toBe(1))
    expect(calls[0].url).toContain("/jobs/j1/quote")
    expect(calls[0].body).toEqual({ amountExcl: 1000, vat: 150, note: "" })
  })
  it("warns when a quote is above the owner's limit", async () => {
    jobs = [job({ status: "QUOTED", quoteExcl: 3000, quoteVat: 450, needsHigherApproval: true })]
    wrap(<MaintenanceJobsPanel requestId="r1" />)
    expect(await screen.findByText(/an approver must approve/)).toBeTruthy()
  })
  it("offers recharge only after the job is finished", async () => {
    jobs = [job({ status: "COMPLETED", finalExcl: 1000, finalVat: 150 })]
    wrap(<MaintenanceJobsPanel requestId="r1" />)
    fireEvent.click(await screen.findByText("Recharge to owner"))
    await waitFor(() => expect(calls.length).toBe(1))
    expect(calls[0].body).toEqual({ to: "OWNER" })
  })
})

describe("owner limit", () => {
  it("shows the saved limit and saves a new one", async () => {
    wrap(<OwnerSpendLimit ownerId="o1" ownerName="Mr Dube" canEdit onClose={() => {}} />)
    const input = (await screen.findByLabelText("Spending limit")) as HTMLInputElement
    await waitFor(() => expect(input.value).toBe("2000"))
    fireEvent.change(input, { target: { value: "5000" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(calls.length).toBe(1))
    expect(calls[0].body).toEqual({ limit: 5000 })
  })
})
