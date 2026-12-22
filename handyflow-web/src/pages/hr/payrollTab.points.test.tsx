import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import PayrollTab from "./PayrollTab"

const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: vi.fn(), put: vi.fn(), delete: vi.fn() } }))
vi.mock("../../hooks/useAuth", () => ({ useAuth: () => ({ user: { userId: "u-me", permissions: ["PAYROLL_READ"] } }) }))

const runRow = { id: "r1", payRunNumber: "PR00001", status: "PREPARED", taxYear: 2027, periodStart: "2026-09-01", periodEnd: "2026-09-30", payDate: "2026-09-25", preparedBy: "u-other" }
const slip = (id: string, employeeId: string, name: string) => ({ id, employeeId, employeeName: name, employeeNumber: "E" + id, grossSalary: 1000, payeAmount: 100, uifEmployee: 10, netPay: 890 })

function respond(url: string) {
  if (url.includes("/warnings/by-person")) return { data: { data: [{ employeeId: "e1", points: ["paid 12 of 22 working days", "benefits of 500.00"] }] } }
  if (url.endsWith("/review")) return { data: { data: { blocking: false, errors: 0, warnings: 0, comparedWith: null, items: [] } } }
  if (url.endsWith("/payslips")) return { data: { data: [slip("s1", "e1", "Thandi Dube"), slip("s2", "e2", "Sipho Zulu")] } }
  if (/\/pay-runs\?/.test(url) || url.endsWith("/pay-runs")) return { data: { data: { content: [runRow] } } }
  return { data: { data: [] } }
}

beforeEach(() => { get.mockReset(); get.mockImplementation((url: string) => Promise.resolve(respond(url))) })
afterEach(() => cleanup())

describe("PayrollTab payslip rows", () => {
  it("shows each person's own points on their row and none on the others", async () => {
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><PayrollTab /></QueryClientProvider>)
    fireEvent.click(await screen.findByText("PR00001"))
    expect(await screen.findByText("Thandi Dube")).toBeTruthy()
    expect(await screen.findByText("2 points to check")).toBeTruthy()
    expect(screen.getAllByText(/points? to check/).length).toBe(1)
    expect(screen.getByLabelText("Points for this payslip").textContent).toContain("paid 12 of 22 working days")
    await waitFor(() => expect(get.mock.calls.some(c => String(c[0]) === "/api/v1/hr/pay-runs/r1/warnings/by-person")).toBe(true))
  })
  it("does not ask for the points before a run is opened", async () => {
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><PayrollTab /></QueryClientProvider>)
    await screen.findByText("PR00001")
    expect(get.mock.calls.some(c => String(c[0]).includes("warnings/by-person"))).toBe(false)
  })
})
