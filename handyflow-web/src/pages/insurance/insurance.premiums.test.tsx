import { afterEach, describe, expect, it, vi } from "vitest"
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import PremiumsTab from "./PremiumsTab"
import ReviewsTab from "./ReviewsTab"
import { coverNote, emptyReview, groupByMonth, overdueText, payDefaults, payProblem, payRequest, reviewProblem, reviewRequest } from "./insurance.logic"

const get = vi.fn(), post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), delete: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: () => true }))
afterEach(() => { cleanup(); get.mockReset(); post.mockReset() })
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

describe("premium logic", () => {
  it("groups by month in order", () => {
    const g = groupByMonth([{ dueDate: "2026-12-01" }, { dueDate: "2026-12-15" }, { dueDate: "2027-01-01" }])
    expect(g.map(x => x.rows.length)).toEqual([2, 1])
  })
  it("words for lateness", () => { expect(overdueText(0)).toBe(""); expect(overdueText(1)).toBe("1 day late"); expect(overdueText(9)).toBe("9 days late") })
  it("checks a payment", () => {
    const today = new Date(2026, 11, 20)
    expect(payProblem({ ...payDefaults(100, today), paidAmount: "" }, today)).toMatch(/amount/i)
    expect(payProblem({ ...payDefaults(100, today), paidOn: "2026-12-25" }, today)).toMatch(/future/i)
    expect(payProblem(payDefaults(100, today), today)).toBeNull()
    expect(payRequest({ paidOn: "2026-12-20", paidAmount: "100", reference: " " })).toEqual({ paidOn: "2026-12-20", paidAmount: 100, reference: null })
  })
  it("checks a review and only sends a changed sum", () => {
    const today = new Date(2026, 11, 20)
    const f = { ...emptyReview(800000, today), replacementCost: "1000000" }
    expect(reviewProblem(f, today)).toBeNull()
    expect(reviewProblem({ ...f, replacementCost: "" }, today)).toMatch(/replace/i)
    expect(reviewProblem({ ...f, newSumInsured: "0" }, today)).toMatch(/more than zero/i)
    expect(reviewRequest(f, 800000).newSumInsured).toBeNull()
    expect(reviewRequest({ ...f, newSumInsured: "1000000" }, 800000).newSumInsured).toBe(1000000)
  })
  it("explains cover against replacement cost", () => {
    expect(coverNote(800000, 1000000)?.tone).toBe("danger")
    expect(coverNote(1000000, 1000000)?.tone).toBe("success")
    expect(coverNote(1500000, 1000000)?.tone).toBe("info")
    expect(coverNote(null, 1000000)).toBeNull()
  })
})

describe("PremiumsTab", () => {
  const row = { id: "i1", policyId: "p1", policyNumber: "POL-1", insurerName: "Santam", lineOfBusiness: "MOTOR", dueDate: "2026-12-01", amount: 450, state: "OVERDUE", paidOn: null, paidAmount: null, reference: null, recordedName: null, daysOverdue: 19 }
  const answer = (url: string) => url.endsWith("/totals") ? { data: { data: { overdueCount: 1, overdueAmount: 450, dueSoonCount: 0, dueSoonAmount: 0, next30Count: 1, next30Amount: 450 } } } : { data: { data: [row] } }
  it("shows overdue instalments and records a payment", async () => {
    get.mockImplementation(async (u: string) => answer(u)); post.mockResolvedValue({ data: { data: { ...row, state: "PAID" } } })
    wrap(<PremiumsTab />)
    expect(await screen.findByText("19 days late")).toBeTruthy()
    await userEvent.click(screen.getByText("Mark paid"))
    await userEvent.click(await screen.findByText("Record payment"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/insurance/premiums/i1/pay", expect.objectContaining({ paidAmount: 450 })))
  })
  it("says so when nothing is waiting", async () => {
    get.mockImplementation(async (u: string) => u.endsWith("/totals") ? answer(u) : { data: { data: [] } })
    wrap(<PremiumsTab />)
    expect(await screen.findByText("Nothing waiting to be paid.")).toBeTruthy()
  })
})

describe("ReviewsTab", () => {
  const due = { policyId: "p1", policyNumber: "POL-1", insurerName: "Santam", lineOfBusiness: "PROPERTY", assetReference: null, sumInsured: 800000, lastReviewedOn: null, lastReplacementCost: null, dueOn: "2026-01-01", state: "OVERDUE", coverPercent: null, underInsured: false }
  it("lists policies needing review and refuses a blank review", async () => {
    get.mockImplementation(async (u: string) => u.includes("/reviews/due") ? { data: { data: [due] } } : { data: { data: [] } })
    wrap(<ReviewsTab />)
    expect(await screen.findByText("Review overdue")).toBeTruthy()
    await userEvent.click(screen.getByText("Review"))
    await userEvent.click(await screen.findByText("Record review"))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/replace/i))
    expect(post).not.toHaveBeenCalled()
  })
})
