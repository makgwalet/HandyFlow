// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import EntitlementCard from "./EntitlementCard"

const api = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const mount = (data: any) => { api.get.mockResolvedValue({ data: { data } }); render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><EntitlementCard /></QueryClientProvider>) }
const view = (o: any = {}) => ({ tier: "TEAM", tierName: "Team", enforcement: "OFF", warning: true, note: "Allowances are shown for information. Nothing is blocked or billed.", price: { monthlyExclVat: 1000, approved: false },
  limits: [{ key: "CREDITOR_CLIENTS", label: "active creditor clients", limit: 2, used: 3, status: "OVER", enforced: true, extraUnitPrice: 25, extraCharge: 25 }, { key: "COLLECTORS", label: "active collectors", limit: null, used: 1, status: "NO_LIMIT", enforced: true, extraUnitPrice: null, extraCharge: 0 }], ...o })

describe("EntitlementCard", () => {
  beforeEach(() => api.get.mockReset())
  afterEach(() => cleanup())
  it("shows nothing when no tier is assigned", async () => {
    mount({ tier: null, limits: [] })
    await new Promise(r => setTimeout(r, 30))
    expect(screen.queryByText(/Your plan/)).toBeNull()
  })
  it("shows usage, the over-allowance status and the extras", async () => {
    mount(view())
    expect(await screen.findByText("Your plan: Team")).toBeTruthy()
    expect(screen.getByText("3 of 2")).toBeTruthy()
    expect(screen.getByText(/Over the allowance/)).toBeTruthy()
    expect(screen.getByText(/extras would be/)).toBeTruthy()
    expect(screen.getByText("1 (no limit)")).toBeTruthy()
    expect(screen.getByText(/not yet approved/)).toBeTruthy()
  })
})
