import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup, waitFor, fireEvent } from "@testing-library/react"
import PosLoyalty from "./PosLoyalty"
import { apiClient } from "../../api/client"
import { useAuthStore } from "../../store/auth.store"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }))
vi.mock("./PosCustomerPicker", () => ({
  default: ({ onPick }: { onPick: (c: unknown) => void }) => <button type="button" onClick={() => onPick({ id: "c1", name: "Cy Customer", blocked: false })}>pick customer</button>,
}))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>
const put = apiClient.put as unknown as ReturnType<typeof vi.fn>
function as(permissions: string[]) { useAuthStore.setState({ user: { permissions } as never, isAuthenticated: true }) }
const member = (over = {}) => ({ customerId: "c1", customerName: "Cy Customer", status: "ACTIVE", pointsBalance: 120, enrolledAt: "2026-12-01T08:00:00Z", withdrawnAt: null, withdrawReason: null, ...over })

describe("PosLoyalty", () => {
  beforeEach(() => { get.mockReset(); post.mockReset(); put.mockReset(); as(["POS_SELL", "POS_READ"]) })
  afterEach(cleanup)

  it("shows a member's points and history", async () => {
    get.mockImplementation((url: string) => Promise.resolve({ data: { data: url.endsWith("/points")
      ? [{ type: "EARN", points: 120, reason: "Sale POS-000042", at: "2026-12-10T08:00:00Z" }, { type: "REVERSE", points: -20, reason: "Refund", at: "2026-12-11T08:00:00Z" }] : member() } }))
    render(<PosLoyalty />)
    fireEvent.click(screen.getByText("pick customer"))
    await waitFor(() => expect(screen.getByText(/Active member/)).toBeTruthy())
    expect(screen.getByText("120")).toBeTruthy()
    await waitFor(() => expect(screen.getByText("Earned on a sale")).toBeTruthy())
    expect(screen.getByText("−20")).toBeTruthy()
    expect(screen.getByText(/no set cash value/)).toBeTruthy()
  })

  it("offers to enrol a non-member and shows the server's reason when consent is missing", async () => {
    get.mockRejectedValue({ response: { status: 404, data: { message: "not a member" } } })
    post.mockRejectedValue({ response: { data: { message: "The customer has not given consent for loyalty" } } })
    render(<PosLoyalty />)
    fireEvent.click(screen.getByText("pick customer"))
    await waitFor(() => expect(screen.getByText(/is not a member/)).toBeTruthy())
    fireEvent.click(screen.getByText("Enrol"))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/not given consent/))
    expect(post.mock.calls[0]).toEqual(["/api/v1/pos/loyalty/members", { customerId: "c1" }])
  })

  it("enrols when consent is on record", async () => {
    get.mockRejectedValue({ response: { status: 404 } })
    post.mockResolvedValue({ data: { data: member({ pointsBalance: 0 }) } })
    render(<PosLoyalty />)
    fireEvent.click(screen.getByText("pick customer"))
    await waitFor(() => fireEvent.click(screen.getByText("Enrol")))
    await waitFor(() => expect(screen.getByRole("status").textContent).toBe("Enrolled."))
  })

  it("does not offer enrolling to someone who cannot sell, or withdrawing to a non-admin", async () => {
    as(["POS_READ"])
    get.mockRejectedValue({ response: { status: 404 } })
    render(<PosLoyalty />)
    fireEvent.click(screen.getByText("pick customer"))
    await waitFor(() => expect(screen.getByText(/is not a member/)).toBeTruthy())
    expect(screen.queryByText("Enrol")).toBeNull()
  })

  it("withdraws only with a reason", async () => {
    as(["POS_LOYALTY_ADMIN", "POS_READ"])
    get.mockImplementation((url: string) => Promise.resolve({ data: { data: url.endsWith("/points") ? [] : member() } }))
    post.mockResolvedValue({ data: { data: member({ status: "WITHDRAWN", withdrawReason: "Asked to leave" }) } })
    get.mockImplementation((url: string) => Promise.resolve({ data: { data: url.endsWith("/points") ? [] : url.endsWith("/settings") ? { enabled: false, earnRate: null } : member() } }))
    render(<PosLoyalty />)
    fireEvent.click(screen.getByText("pick customer"))
    await waitFor(() => fireEvent.click(screen.getByText("Withdraw this member…")))
    fireEvent.click(screen.getByText("Withdraw"))
    expect(screen.getAllByRole("alert")[0].textContent).toMatch(/Say why/)
    expect(post).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText("Why"), { target: { value: "Asked to leave" } })
    fireEvent.click(screen.getByText("Withdraw"))
    await waitFor(() => expect(screen.getByText(/Withdrawn: Asked to leave/)).toBeTruthy())
    expect(post.mock.calls[0]).toEqual(["/api/v1/pos/loyalty/members/c1/withdraw", { reason: "Asked to leave" }])
  })

  it("saves settings with a checked earn rate and refuses a bad one", async () => {
    as(["POS_LOYALTY_ADMIN"])
    get.mockResolvedValue({ data: { data: { enabled: false, earnRate: null } } })
    put.mockResolvedValue({ data: { data: {} } })
    render(<PosLoyalty />)
    await waitFor(() => expect((screen.getByText("Save settings") as HTMLButtonElement).disabled).toBe(false))
    fireEvent.click(screen.getByLabelText("Loyalty is on"))
    fireEvent.change(screen.getByLabelText("Points earned per rand (blank for none)"), { target: { value: "1,5" } })
    fireEvent.click(screen.getByText("Save settings"))
    expect(screen.getAllByRole("alert")[0].textContent).toMatch(/dot/)
    expect(put).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText("Points earned per rand (blank for none)"), { target: { value: "1.5" } })
    fireEvent.click(screen.getByText("Save settings"))
    await waitFor(() => expect(screen.getByText("Saved.")).toBeTruthy())
    expect(put.mock.calls[0]).toEqual(["/api/v1/pos/loyalty/settings", { enabled: true, earnRate: 1.5 }])
  })

  it("shows the points report and an alarm when balances disagree", async () => {
    as(["POS_MANAGE"])
    get.mockResolvedValue({ data: { data: { from: "a", to: "b", days: 30, enabled: true, earnRate: 1, activeMembers: 12, withdrawnMembers: 2, pointsOutstanding: 4000, pointsEarned: 1000,
      pointsReversed: 250, reversedPercent: 25, pointsExpired: 0, pointsAdjusted: 0, pointsRedeemed: 0, outOfBalance: 1, outOfBalanceMembers: ["m1"] } } })
    render(<PosLoyalty />)
    fireEvent.click(screen.getByText("Show"))
    await waitFor(() => expect(screen.getByText(/Do not rely on these figures/)).toBeTruthy())
    expect(get.mock.calls[0]).toEqual(["/api/v1/pos/loyalty/report", { params: { days: 30 } }])
    expect(screen.getByText(/25%/)).toBeTruthy()
  })

  it("says so when the user has no loyalty rights", () => {
    as([])
    render(<PosLoyalty />)
    expect(screen.getByText(/do not have access/)).toBeTruthy()
  })
})
