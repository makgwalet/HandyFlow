// Commercial lease and late charge screens render with sample data.
import { describe, it, expect, vi, afterEach, beforeEach } from "vitest"
import { render, screen, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const data: Record<string, unknown> = {}
vi.mock("../../api/client", () => ({
  apiClient: {
    get: vi.fn(async (url: string) => { const k = Object.keys(data).find(x => url.includes(x)); return { status: 200, data: { data: k ? data[k] : [] } } }),
    post: vi.fn(async () => ({ status: 200, data: {} })), put: vi.fn(async () => ({ status: 200, data: {} })),
  },
}))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
vi.mock("./LeasePicker", () => ({ default: () => <div>lease picker</div> }))

import CommercialTab from "./CommercialTab"
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
afterEach(cleanup)
beforeEach(() => { for (const k of Object.keys(data)) delete data[k] })

describe("commercial and late charges", () => {
  it("shows the late charge preview rows and settings", async () => {
    data["/late-charges/settings"] = { interestRatePercent: 10.5, lateFee: 50 }
    data["/late-charges/preview"] = { year: 2026, month: 11, posted: 0, rows: [{ leaseId: "l1", lessee: "Thandi", unit: "1A", overdue: 8500, interest: 73.4, fee: 50 }] }
    wrap(<CommercialTab part="late" />)
    await waitFor(() => expect(screen.getByText(/Thandi/)).toBeTruthy())
    expect(screen.getByDisplayValue("10.5")).toBeTruthy(); expect(screen.getByText("Charge these")).toBeTruthy()
  })
  it("asks for a tenant on the commercial screen", () => {
    wrap(<CommercialTab part="commercial" />)
    expect(screen.getByText("lease picker")).toBeTruthy()
  })
})
