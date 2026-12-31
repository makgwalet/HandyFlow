// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import CollAgencyPortalStatement from "./CollAgencyPortalStatement"

const api = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock("../../api/collectionsPortal.client", () => ({ collectionsPortalClient: api }))

const stmt = (o: any = {}) => ({
  from: "2026-11-01", to: "2026-11-30", openingBalance: 1000, received: 500, reversed: 500, paidToClient: 0, closingBalance: 1000,
  lines: [
    { id: "a", date: "2026-11-02", type: "RECEIPT", description: "", reference: "EFT-1", accountReference: "ACC-9", signedAmount: 500, balanceAfter: 1500 },
    { id: "b", date: "2026-11-03", type: "REVERSAL", description: "", reference: null, accountReference: "ACC-9", signedAmount: -500, balanceAfter: 1000 },
  ], ...o,
})
function mount(s: any) {
  api.get.mockResolvedValue({ data: s })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><CollAgencyPortalStatement clientId="c1" /></QueryClientProvider>)
}

describe("CollAgencyPortalStatement", () => {
  beforeEach(() => vi.clearAllMocks())
  afterEach(() => cleanup())

  it("shows opening balance, each line and closing balance", async () => {
    mount(stmt())
    expect(await screen.findByText(/Balance held at the start/)).toBeTruthy()
    expect(screen.getByText(/Payment received · account ACC-9/)).toBeTruthy()
    expect(screen.getByText(/Payment reversed · account ACC-9/)).toBeTruthy()
    expect(screen.getByText(/Balance held at the end/)).toBeTruthy()
    expect(screen.queryByText(/does not add up/)).toBeNull()
  })

  it("refuses to present a statement that does not add up", async () => {
    mount(stmt({ closingBalance: 1234 }))
    expect(await screen.findByText(/does not add up/)).toBeTruthy()
  })

  it("says so when the period has no movements", async () => {
    mount(stmt({ lines: [], received: 0, reversed: 0, closingBalance: 1000 }))
    expect(await screen.findByText(/No movements in this period/)).toBeTruthy()
  })

  it("does not ask for a back-to-front period", async () => {
    mount(stmt())
    await screen.findByText(/Balance held at the start/)
    api.get.mockClear()
    fireEvent.change(screen.getByLabelText("To"), { target: { value: "2000-01-01" } })
    expect(await screen.findByText(/cannot be before the first day/)).toBeTruthy()
    await waitFor(() => expect(api.get).not.toHaveBeenCalled())
  })
})
