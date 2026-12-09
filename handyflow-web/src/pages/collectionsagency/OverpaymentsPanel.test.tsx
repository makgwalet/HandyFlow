// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import OverpaymentsPanel from "./OverpaymentsPanel"

const api = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const mount = (rows: any[]) => { api.get.mockResolvedValue({ data: rows }); render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><OverpaymentsPanel clientId="c1" /></QueryClientProvider>) }

describe("OverpaymentsPanel", () => {
  beforeEach(() => vi.clearAllMocks())
  afterEach(() => cleanup())
  it("warns that the excess is still in the amount held", async () => {
    mount([{ id: "1", clientId: "c1", debtorName: "J Debtor", accountReference: "R-1", overpaidAmount: 50 }, { id: "2", clientId: "c2", debtorName: "Other", accountReference: null, overpaidAmount: 9 }])
    expect(await screen.findByText(/on 1 account$/)).toBeTruthy()
    expect(screen.getByText(/a remittance would include it/)).toBeTruthy()
    expect(screen.queryByText(/Other/)).toBeNull()
  })
  it("shows nothing when nothing is overpaid", async () => {
    mount([])
    await new Promise(r => setTimeout(r, 30))
    expect(screen.queryByText(/above what was owed/)).toBeNull()
  })
})
