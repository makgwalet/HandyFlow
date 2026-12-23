// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import WhseAccrualBackfill from "./WhseAccrualBackfill"

let perms: string[] = []
vi.mock("../../hooks/usePermission", () => ({ usePermissions: (ps: string[]) => ps.some(p => perms.includes(p)) }))
const post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { post: (...a: unknown[]) => post(...a) } }))

const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { mutations: { retry: false } } })}><WhseAccrualBackfill /></QueryClientProvider>)

beforeEach(() => { post.mockReset(); perms = [] })
afterEach(cleanup)

describe("make up missed days", () => {
  it("is hidden from people without the billing rights, including managers", () => {
    perms = ["WAREHOUSING_MANAGE", "WAREHOUSING_READ"]
    wrap()
    expect(screen.queryByText(/Make up missed days/)).toBeNull()
  })

  it("shows for BILLING_PREPARE and for ADMIN", () => {
    perms = ["WAREHOUSING_BILLING_PREPARE"]
    wrap()
    expect(screen.getByText(/Make up missed days/)).toBeTruthy()
    cleanup(); perms = ["WAREHOUSING_ADMIN"]
    wrap()
    expect(screen.getByText(/Make up missed days/)).toBeTruthy()
  })

  it("sends the chosen days and reports what was written", async () => {
    perms = ["WAREHOUSING_ADMIN"]
    post.mockResolvedValue({ data: { data: { days: [{ date: "2026-12-20", rowsWritten: 5, failed: false }, { date: "2026-12-21", rowsWritten: 0, failed: false }], totalRowsWritten: 5, failedDays: 0 } } })
    wrap()
    fireEvent.click(screen.getByText(/Make up missed days/))
    fireEvent.change(screen.getByLabelText("From"), { target: { value: "2026-12-20" } })
    fireEvent.change(screen.getByLabelText("To"), { target: { value: "2026-12-21" } })
    fireEvent.click(screen.getByText("Make up days"))
    await waitFor(() => expect(screen.getByRole("status").textContent).toMatch(/5 accrual rows written over 2 days/))
    expect(post).toHaveBeenCalledWith("/api/v1/warehousing/billing/accrual/backfill", { from: "2026-12-20", to: "2026-12-21" })
    expect(screen.queryByRole("alert")).toBeNull()
  })

  it("names the days that failed", async () => {
    perms = ["WAREHOUSING_ADMIN"]
    post.mockResolvedValue({ data: { data: { days: [{ date: "2026-12-20", rowsWritten: 0, failed: true }], totalRowsWritten: 0, failedDays: 1 } } })
    wrap()
    fireEvent.click(screen.getByText(/Make up missed days/))
    fireEvent.click(screen.getByText("Make up days"))
    expect((await screen.findByRole("alert")).textContent).toMatch(/1 day failed: 2026-12-20/)
  })

  it("shows the server's refusal", async () => {
    perms = ["WAREHOUSING_ADMIN"]
    post.mockRejectedValue({ response: { data: { message: "Only finished days can be accrued." } } })
    wrap()
    fireEvent.click(screen.getByText(/Make up missed days/))
    fireEvent.click(screen.getByText("Make up days"))
    expect((await screen.findByRole("alert")).textContent).toMatch(/Only finished days/)
  })
})
