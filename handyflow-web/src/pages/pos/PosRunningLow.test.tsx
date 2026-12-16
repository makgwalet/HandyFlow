import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import PosRunningLow from "./PosRunningLow"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>

function show(source?: string, max?: number) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><PosRunningLow stockSource={source} max={max} /></QueryClientProvider>)
}
const row = (n: string, u = "REORDER") => ({ catalogueItemId: n, itemName: n, available: 2, daysCover: 3.2, suggestedQty: 12, urgency: u, reason: "x" })

describe("PosRunningLow", () => {
  beforeEach(() => { get.mockReset(); get.mockResolvedValue({ data: { data: [] } }) })
  afterEach(cleanup)

  it("does not even ask Supply Chain before the stock has moved there", async () => {
    const { container } = show("POS")
    await new Promise((r) => setTimeout(r, 30))
    expect(get).not.toHaveBeenCalled()
    expect(container.firstChild).toBeNull()
  })

  it("shows the rows and a link when Supply Chain holds the stock", async () => {
    get.mockResolvedValue({ data: { data: [row("Bolts"), row("Nuts", "STOCKOUT")] } })
    show("SUPPLYCHAIN")
    await waitFor(() => expect(screen.getByText("Running low (from Supply Chain)")).toBeTruthy())
    expect(get).toHaveBeenCalledWith("/api/v1/supply-chain/replenishment")
    const cells = screen.getAllByRole("row").map((r) => r.textContent)
    expect(cells[1]).toContain("Nuts")           // stock-outs first
    expect(screen.getByText("Out of stock")).toBeTruthy()
    expect(screen.getByRole("link").getAttribute("href")).toBe("/supply-chain/replenishment")
  })

  it("says how many more there are when it caps the list", async () => {
    get.mockResolvedValue({ data: { data: [row("A"), row("B"), row("C")] } })
    show("SUPPLYCHAIN", 2)
    await waitFor(() => expect(screen.getByText("1 more in Supply Chain")).toBeTruthy())
  })

  it("draws nothing when there is nothing to reorder or the server refuses", async () => {
    const a = show("SUPPLYCHAIN")
    await waitFor(() => expect(get).toHaveBeenCalled())
    expect(a.container.firstChild).toBeNull()
    cleanup(); get.mockReset(); get.mockRejectedValue({ response: { status: 403 } })
    const b = show("SUPPLYCHAIN")
    await waitFor(() => expect(get).toHaveBeenCalled())
    expect(b.container.firstChild).toBeNull()
  })
})
