// Owner screens render with sample data.
import { describe, it, expect, vi, afterEach, beforeEach } from "vitest"
import { render, screen, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const data: Record<string, unknown> = {}
vi.mock("../../api/client", () => ({
  apiClient: {
    get: vi.fn(async (url: string) => { const k = Object.keys(data).find(x => url.endsWith(x)); return { status: 200, data: { data: k ? data[k] : [] } } }),
    post: vi.fn(async () => ({ status: 200, data: {} })), put: vi.fn(async () => ({ status: 200, data: {} })), delete: vi.fn(async () => ({ status: 200, data: {} })),
  },
}))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
vi.mock("../agriculture/agDownload", () => ({ downloadFile: vi.fn() }))

import OwnersTab from "./OwnersTab"
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
afterEach(cleanup)
beforeEach(() => { for (const k of Object.keys(data)) delete data[k] })

const owner = { id: "o1", name: "Mr Naidoo", email: null, phone: null, address: null, vatNumber: null, bankName: "FNB", branchCode: "250655", accountMasked: "****4321", commissionPercent: 8, commissionVat: true, reservePerMonth: 500, active: true, properties: 2 }

describe("owners", () => {
  it("lists owners with a masked account and the property assignment", async () => {
    data["/owners"] = [owner]; data["/owners/properties"] = [{ propertyId: "p1", name: "Rose Court", ownerId: "o1" }]
    wrap(<OwnersTab part="owners" />)
    await waitFor(() => expect(screen.getByText(/\*\*\*\*4321/)).toBeTruthy())
    expect(screen.getByText("Rose Court")).toBeTruthy()
    expect(screen.getByText("8% + VAT")).toBeTruthy()
  })
  it("shows a draft statement with an Issue button and a carried shortfall", async () => {
    data["/owners"] = [owner]
    data["/owners/statements"] = [
      { id: "s1", ownerId: "o1", owner: "Mr Naidoo", year: 2026, month: 11, number: null, collected: 50000, commission: 4600, expenses: 2500, reserve: 500, payout: 42400, carriedForward: 0, status: "DRAFT", paidOn: null },
      { id: "s2", ownerId: "o1", owner: "Mr Naidoo", year: 2026, month: 10, number: "OS-2026-00001", collected: 1000, commission: 92, expenses: 3000, reserve: 0, payout: 0, carriedForward: -2092, status: "ISSUED", paidOn: null }]
    wrap(<OwnersTab part="statements" />)
    await waitFor(() => expect(screen.getByText("Issue")).toBeTruthy())
    expect(screen.getAllByText("PDF").length).toBe(2)
    expect(screen.getByText(/carry/)).toBeTruthy()
    expect(screen.queryByText("Mark paid")).toBeNull()
  })
  it("totals the trust requirement", async () => {
    data["/owners/trust"] = [{ ownerId: "o1", owner: "Mr Naidoo", payoutsOwing: 42400, reservesHeld: 500, depositsHeld: 10000, thisMonthCollected: 0, required: 52900 }]
    wrap(<OwnersTab part="trust" />)
    await waitFor(() => expect(screen.getByText("Mr Naidoo")).toBeTruthy())
    expect(screen.getAllByText(/52.900/).length).toBeGreaterThan(0)
  })
})
