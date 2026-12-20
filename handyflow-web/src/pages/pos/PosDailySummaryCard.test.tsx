import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup } from "@testing-library/react"
import PosDailySummaryCard from "./PosDailySummaryCard"
import { apiClient } from "../../api/client"
import { useAuthStore } from "../../store/auth.store"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), put: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>
const put = apiClient.put as unknown as ReturnType<typeof vi.fn>
const as = (permissions: string[]) => useAuthStore.setState({ user: { permissions } as never })

describe("daily takings email card", () => {
  beforeEach(() => { get.mockReset(); put.mockReset() })
  afterEach(cleanup)

  it("lets an administrator switch it on and save the address", async () => {
    as(["POS_ADMIN"])
    get.mockResolvedValueOnce({ data: { data: { on: false, email: null } } })
    put.mockResolvedValueOnce({ data: {} })
    render(<PosDailySummaryCard />)
    fireEvent.click(await screen.findByRole("checkbox"))
    fireEvent.change(screen.getByLabelText("Daily summary address"), { target: { value: "owner@shop.co.za" } })
    fireEvent.click(screen.getByText("Save"))
    expect(await screen.findByText("Saved")).toBeTruthy()
    expect(put.mock.calls[0]).toEqual(["/api/v1/pos/settings/daily-summary", { on: true, email: "owner@shop.co.za" }])
  })

  it("is read-only for a manager", async () => {
    as(["POS_MANAGE"])
    get.mockResolvedValueOnce({ data: { data: { on: true, email: "o@s.co" } } })
    render(<PosDailySummaryCard />)
    const box = (await screen.findByRole("checkbox")) as HTMLInputElement
    expect(box.checked).toBe(true); expect(box.disabled).toBe(true)
    expect(screen.queryByText("Save")).toBeNull()
  })

  it("shows nothing when the settings cannot be read", async () => {
    as(["POS_READ"])
    get.mockRejectedValueOnce({ response: { status: 403 } })
    const { container } = render(<PosDailySummaryCard />)
    await new Promise((r) => setTimeout(r, 20))
    expect(container.textContent).toBe("")
  })
})
