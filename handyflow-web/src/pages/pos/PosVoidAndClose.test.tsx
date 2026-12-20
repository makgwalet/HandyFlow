import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import PosVoidButton from "./PosVoidButton"
import PosCloseResult from "./PosCloseResult"
import { apiClient } from "../../api/client"
import { useAuthStore } from "../../store/auth.store"

vi.mock("../../api/client", () => ({ apiClient: { request: vi.fn() } }))
const request = apiClient.request as unknown as ReturnType<typeof vi.fn>
const as = (permissions: string[]) => useAuthStore.setState({ user: { permissions } as never })

describe("void from the web till", () => {
  beforeEach(() => { request.mockReset() })
  afterEach(() => { cleanup() })

  it("is hidden from a cashier without the void right", () => {
    as(["POS_SELL"])
    const { container } = render(<PosVoidButton saleId="s1" saleNumber="POS-1" onDone={() => {}} />)
    expect(container.textContent).toBe("")
  })

  it("needs a reason, then voids and tells the page", async () => {
    as(["POS_VOID"])
    request.mockResolvedValueOnce({ data: {} })
    const onDone = vi.fn()
    render(<PosVoidButton saleId="s1" saleNumber="POS-1" onDone={onDone} />)
    fireEvent.click(screen.getByText("Void"))
    expect((screen.getByText("Void sale") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByRole("dialog").querySelector("input")!, { target: { value: "Rung twice" } })
    fireEvent.click(screen.getByText("Void sale"))
    await waitFor(() => expect(onDone).toHaveBeenCalled())
    expect(request.mock.calls[0][0]).toMatchObject({ url: "/api/v1/pos/transactions/s1/void", method: "POST", data: { reason: "Rung twice" } })
  })

  it("shows the server's refusal", async () => {
    as(["POS_ADMIN"])
    request.mockRejectedValueOnce({ response: { data: { message: "Already voided." } } })
    render(<PosVoidButton saleId="s1" saleNumber="POS-1" onDone={() => {}} />)
    fireEvent.click(screen.getByText("Void"))
    fireEvent.change(screen.getByRole("dialog").querySelector("input")!, { target: { value: "Mistake" } })
    fireEvent.click(screen.getByText("Void sale"))
    expect(await screen.findByText("Already voided.")).toBeTruthy()
  })
})

describe("close result", () => {
  afterEach(() => { cleanup() })
  it("says short, over or exact only after the close", () => {
    const { rerender } = render(<PosCloseResult result={{ sessionNumber: "S1", closingFloat: 90, expectedCash: 100, cashVariance: -10 }} onClose={() => {}} />)
    expect(screen.getByText("Short by R10.00")).toBeTruthy()
    rerender(<PosCloseResult result={{ sessionNumber: "S1", closingFloat: 110, expectedCash: 100, cashVariance: 10 }} onClose={() => {}} />)
    expect(screen.getByText("Over by R10.00")).toBeTruthy()
    rerender(<PosCloseResult result={{ sessionNumber: "S1", closingFloat: 100, expectedCash: 100, cashVariance: 0 }} onClose={() => {}} />)
    expect(screen.getByText("Exact")).toBeTruthy()
  })
})
