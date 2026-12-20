import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup } from "@testing-library/react"
import PosLedgerCodesCard from "./PosLedgerCodesCard"
import { apiClient } from "../../api/client"
import { useAuthStore } from "../../store/auth.store"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), put: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>
const put = apiClient.put as unknown as ReturnType<typeof vi.fn>
const as = (permissions: string[]) => useAuthStore.setState({ user: { permissions } as never })

describe("ledger codes card", () => {
  beforeEach(() => { get.mockReset(); put.mockReset() })
  afterEach(cleanup)

  it("saves the codes, sending empty boxes as null", async () => {
    as(["POS_ADMIN"])
    get.mockResolvedValueOnce({ data: { data: { card: null, eft: null, paidOut: null, drop: null } } })
    put.mockResolvedValueOnce({ data: {} })
    render(<PosLedgerCodesCard />)
    fireEvent.change(await screen.findByLabelText("Card takings account"), { target: { value: " 1020 " } })
    fireEvent.change(screen.getByLabelText("Cash drops account"), { target: { value: "1030" } })
    fireEvent.click(screen.getByText("Save"))
    expect(await screen.findByText("Saved")).toBeTruthy()
    expect(put.mock.calls[0]).toEqual(["/api/v1/pos/settings/ledger-codes", { card: "1020", eft: null, paidOut: null, drop: "1030" }])
  })

  it("is read-only for a manager", async () => {
    as(["POS_MANAGE"])
    get.mockResolvedValueOnce({ data: { data: { card: "1020", eft: null, paidOut: null, drop: null } } })
    render(<PosLedgerCodesCard />)
    const box = (await screen.findByLabelText("Card takings account")) as HTMLInputElement
    expect(box.value).toBe("1020"); expect(box.disabled).toBe(true)
    expect(screen.queryByText("Save")).toBeNull()
  })

  it("shows the server's message when a code is refused", async () => {
    as(["POS_ADMIN"])
    get.mockResolvedValueOnce({ data: { data: {} } })
    put.mockRejectedValueOnce({ response: { data: { message: "An account code can only use letters, digits, dot, dash and underscore" } } })
    render(<PosLedgerCodesCard />)
    fireEvent.change(await screen.findByLabelText("EFT takings account"), { target: { value: "x y" } })
    fireEvent.click(screen.getByText("Save"))
    expect((await screen.findByRole("alert")).textContent).toContain("letters, digits")
  })

  it("shows nothing when the settings cannot be read", async () => {
    as(["POS_READ"])
    get.mockRejectedValueOnce({ response: { status: 403 } })
    const { container } = render(<PosLedgerCodesCard />)
    await new Promise((r) => setTimeout(r, 20))
    expect(container.textContent).toBe("")
  })
})
