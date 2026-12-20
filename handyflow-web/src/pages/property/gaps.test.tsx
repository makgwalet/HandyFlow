// Deposit deductions can be filled from the signed move-out report.
import { describe, it, expect, vi, afterEach, beforeEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const data: Record<string, unknown> = {}
vi.mock("../../api/client", () => ({
  apiClient: {
    get: vi.fn(async (url: string) => { const k = Object.keys(data).filter(x => url.includes(x)).sort((a, b) => b.length - a.length)[0]; return { status: 200, data: { data: k ? data[k] : [] } } }),
    post: vi.fn(async () => ({ status: 200, data: {} })), put: vi.fn(async () => ({ status: 200, data: {} })), delete: vi.fn(async () => ({ status: 200, data: {} })),
  },
}))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
vi.mock("../agriculture/agDownload", () => ({ downloadFile: vi.fn() }))
vi.mock("../../api/bankAccounts", () => ({ fetchBankAccounts: vi.fn(async () => []) }))

import DepositsTab from "./DepositsTab"
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
afterEach(cleanup)
beforeEach(() => { for (const k of Object.keys(data)) delete data[k] })

describe("deposit deductions from the move-out report", () => {
  it("fills what for, why, evidence and amount from a finding", async () => {
    data["/deposits"] = [{ leaseId: "l1", lessee: "Thandi", unit: "1A", required: 8500, held: 8500, interest: 0, status: "HELD", leaseEnd: "2026-11-30", refundDeadline: "2026-12-21", refundOverdue: false }]
    data["/leases/l1/deposit"] = { leaseId: "l1", lessee: "Thandi", unit: "1A", required: 8500, held: 8500, interest: 0, deductions: 0, refundIfSettledToday: 8500, status: "HELD", leaseEnd: null, refundDeadline: null, refundOverdue: false, deductionItems: [], interestMonths: [], settlement: null, warnings: [] }
    data["/inspection-findings"] = [{ report: "IR-2026-00002", label: "Lounge · Walls", condition: "DAMAGED", notes: "Large crack", estCost: 850, photos: "P1, P2" }]
    wrap(<DepositsTab />)
    fireEvent.click(await screen.findByText("Thandi"))
    const pick = await screen.findByLabelText("From the move-out inspection")
    await waitFor(() => expect(screen.getByText(/Lounge · Walls/)).toBeTruthy())
    fireEvent.change(pick, { target: { value: "0" } })
    expect((screen.getByDisplayValue("Lounge · Walls") as HTMLInputElement).value).toBe("Lounge · Walls")
    expect((screen.getByDisplayValue(/Inspection report IR-2026-00002, photos P1, P2/) as HTMLInputElement).value).toContain("P1, P2")
    expect((screen.getByDisplayValue("850") as HTMLInputElement).value).toBe("850")
  })
})
