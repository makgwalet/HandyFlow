import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup } from "@testing-library/react"
import PosSuspiciousReport from "./PosSuspiciousReport"
import { apiClient } from "../../api/client"
import { useAuthStore } from "../../store/auth.store"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>
const as = (permissions: string[]) => useAuthStore.setState({ user: { permissions } as never })
const person = (o: object) => ({ key: "k", name: "Bob", sales: 10, salesTotal: 1000, discountTotal: 0, refunds: 0, refundsTotal: 0, voids: 0, voidsTotal: 0, paidOuts: 0, paidOutsTotal: 0, shortShifts: 0, shortTotal: 0, flags: [], ...o })

describe("who stands out", () => {
  beforeEach(() => { get.mockReset() })
  afterEach(cleanup)

  it("is hidden from a cashier", () => {
    as(["POS_SELL", "POS_READ"])
    const { container } = render(<PosSuspiciousReport />)
    expect(container.textContent).toBe("")
  })

  it("shows the flags in words for a manager", async () => {
    as(["POS_MANAGE"])
    get.mockResolvedValueOnce({ data: { data: { from: "a", to: "b", everyone: person({}), notes: ["A flag is a reason to look, not proof."],
      people: [person({ flags: ["8 cash paid-outs from the drawer"] }), person({ key: "j", name: "Ann" })] } } })
    render(<PosSuspiciousReport />)
    fireEvent.click(screen.getByText("Show"))
    expect(await screen.findByText(/8 cash paid-outs/)).toBeTruthy()
    expect(screen.getByText("Ann")).toBeTruthy()
    expect(get.mock.calls[0][0]).toBe("/api/v1/pos/reports/suspicious-activity")
  })

  it("asks for the CSV as a file", async () => {
    as(["POS_ADMIN"])
    const create = vi.fn(() => "blob:x"); const revoke = vi.fn()
    ;(URL as unknown as { createObjectURL: unknown }).createObjectURL = create
    ;(URL as unknown as { revokeObjectURL: unknown }).revokeObjectURL = revoke
    get.mockResolvedValueOnce({ data: "Number,Date\r\n" })
    render(<PosSuspiciousReport />)
    fireEvent.click(screen.getByText("Download all transactions (CSV)"))
    await new Promise((r) => setTimeout(r, 20))
    expect(get.mock.calls[0][0]).toBe("/api/v1/pos/exports/transactions.csv")
    expect(get.mock.calls[0][1].responseType).toBe("blob")
    expect(create).toHaveBeenCalled()
  })

  it("shows the server's message when the range is refused", async () => {
    as(["POS_MANAGE"])
    get.mockRejectedValueOnce({ response: { data: { message: "Choose at most 366 days" } } })
    render(<PosSuspiciousReport />)
    fireEvent.click(screen.getByText("Show"))
    expect((await screen.findByRole("alert")).textContent).toContain("366")
  })
})
