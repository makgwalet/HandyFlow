// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import DuplicatesTab from "./DuplicatesTab"

const api = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const cs = (o: any) => ({ id: "x", caseNumber: "DC-1", customerId: null, debtorName: "Acme", email: "a@x.com", phone: null, status: "DEMAND_SENT", outstanding: 100, ...o })
function mount(data: any) {
  api.get.mockResolvedValue({ data: { data: data } })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><DuplicatesTab /></QueryClientProvider>)
}
describe("DuplicatesTab", () => {
  beforeEach(() => api.get.mockReset())
  afterEach(() => cleanup())
  it("shows each group with why, strength and the cases in it", async () => {
    mount({ totalGroups: 2, truncated: false, groups: [
      { cases: [cs({ id: "1", caseNumber: "DC-1" }), cs({ id: "2", caseNumber: "DC-2", debtorName: "Acme Pty", status: "OPEN" })], reasons: ["EMAIL"], strong: true, combinedOutstanding: 200 },
      { cases: [cs({ id: "3", caseNumber: "DC-3", email: null }), cs({ id: "4", caseNumber: "DC-4", email: null })], reasons: ["NAME"], strong: false, combinedOutstanding: 50 },
    ] })
    expect(await screen.findByText("2 groups of cases may be the same debtor.")).toBeTruthy()
    expect(screen.getByText("Likely the same debtor")).toBeTruthy()
    expect(screen.getByText(/Same name only, check before acting/)).toBeTruthy()
    expect(screen.getByText("DC-2")).toBeTruthy()
    expect(screen.getAllByText(/demand sent/).length).toBeGreaterThan(0)
  })
  it("says so when there are none", async () => {
    mount({ totalGroups: 0, truncated: false, groups: [] })
    expect(await screen.findByText("No open cases look like duplicates.")).toBeTruthy()
  })
  it("shows an error when loading fails", async () => {
    api.get.mockRejectedValueOnce(new Error("x"))
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><DuplicatesTab /></QueryClientProvider>)
    await waitFor(() => expect(screen.getByRole("alert")).toBeTruthy())
  })
})
