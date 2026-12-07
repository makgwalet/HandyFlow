import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import DispatchesTab from "./DispatchesTab"
import { currentSaMonth } from "./listSummaryOps"

const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: vi.fn(), put: vi.fn(), delete: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: () => true }))
vi.mock("../../hooks/useModule", () => ({ useModule: () => ({ on: false }) }))

let summary: any
const dispatch = (id: string, name: string) => ({ id, tankId: "t1", recipientName: name, litresDispensed: 100, dispatchedAt: new Date().toISOString(), reversedAt: null })

function mount() {
  get.mockImplementation((url: string) => {
    if (url.includes("/dispatches/summary")) return Promise.resolve({ data: { data: summary } })
    if (url.includes("/api/v1/fuel/dispatches?")) return Promise.resolve({ data: { data: { content: [dispatch("d1", "Truck 1"), dispatch("d2", "Truck 2")] } } })
    return Promise.resolve({ data: { data: [] } })
  })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><DispatchesTab /></QueryClientProvider>)
}

describe("DispatchesTab server totals", () => {
  beforeEach(() => { get.mockReset(); summary = null })
  afterEach(cleanup)

  it("shows the server's counts and says the list is shorter than the month", async () => {
    summary = { month: currentSaMonth(), count: 480, reversedCount: 2, litres: 61000, uniqueRecipients: 17 }
    mount()
    expect(await screen.findByText("480")).toBeTruthy()
    expect(screen.getByText("17")).toBeTruthy()
    expect(await screen.findByText(/Showing the latest 2 of 482 dispatches this month/)).toBeTruthy()
  })

  it("uses its own totals, and no note, when the server gives no summary", async () => {
    mount()
    expect(await screen.findByText("Total dispatches")).toBeTruthy()
    expect(screen.queryByText(/Showing the latest/)).toBeNull()
  })

  it("the usage view costs fuel at the tank's cost, not the selling price, and says so", async () => {
    get.mockImplementation((url: string) => {
      if (url.includes("/dispatches/summary")) return Promise.resolve({ data: { data: null } })
      if (url.includes("/api/v1/fuel/dispatches?")) return Promise.resolve({ data: { data: { content: [
        { ...dispatch("d1", "Truck 1"), litresDispensed: 10, pricePerLitre: 25, costPerLitreAtSale: 20 },
        { ...dispatch("d2", "Truck 2"), litresDispensed: 10, pricePerLitre: 25, costPerLitreAtSale: null },
      ] } } })
      return Promise.resolve({ data: { data: [] } })
    })
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><DispatchesTab /></QueryClientProvider>)
    fireEvent.click(await screen.findByText("By Vehicle / Cost Center"))
    expect((await screen.findAllByText(/R 200[.,]00/)).length).toBeGreaterThan(0) // 10 L at the tank's R20
    expect(screen.getAllByText(/R 250[.,]00/).length).toBeGreaterThan(0) // 10 L at the selling price: no cost recorded
    expect(screen.getByText(/average cost when the fuel left/)).toBeTruthy()
  })

  it("asks the server for the selected month, so an older month is not cut off by the latest-200 limit", async () => {
    mount()
    await screen.findByText("Total dispatches")
    const listCalls = get.mock.calls.map(c => String(c[0])).filter(u => u.includes("/api/v1/fuel/dispatches?"))
    expect(listCalls.length).toBeGreaterThan(0)
    expect(listCalls[0]).toContain(`month=${currentSaMonth()}`)
  })
})
