import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup, waitFor, fireEvent } from "@testing-library/react"
import PosGiftCards from "./PosGiftCards"
import { apiClient } from "../../api/client"
import { useAuthStore } from "../../store/auth.store"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>

function as(permissions: string[]) { useAuthStore.setState({ user: { permissions } as never, isAuthenticated: true }) }
const card = (over = {}) => ({ id: "c1", kind: "GIFT_CARD", maskedCode: "GC-••••-••••-4T8B", status: "ACTIVE", faceValue: 100, balance: 100, expiresAt: null,
  customerId: null, issuedAt: null, activatedAt: null, spendable: true, problem: null, ...over })

describe("PosGiftCards", () => {
  beforeEach(() => { get.mockReset(); post.mockReset(); as(["POS_CARD_ISSUE", "POS_SELL"]) })
  afterEach(cleanup)

  it("shows nothing but a notice to someone with no gift card rights", () => {
    as(["POS_READ"])
    render(<PosGiftCards />)
    expect(screen.getByText(/do not have access/)).toBeTruthy()
    expect(screen.queryByText("Sell card")).toBeNull()
  })

  it("sells a card for cash, shows the code once, then removes it on Done", async () => {
    post.mockResolvedValue({ data: { data: { card: card(), code: "GC-7K2M-Q9XD-4T8B", change: 20, repeat: false, slipNumber: "GCS-000001" } } })
    render(<PosGiftCards />)
    fireEvent.change(screen.getByLabelText("Card value (R)"), { target: { value: "100" } })
    fireEvent.change(screen.getByLabelText("Cash handed over (R)"), { target: { value: "120" } })
    expect(screen.getByText(/Change:/)).toBeTruthy()
    fireEvent.click(screen.getByText("Sell card"))
    await waitFor(() => expect(screen.getByTestId("card-code").textContent).toBe("GC-7K2M-Q9XD-4T8B"))
    const [url, body] = post.mock.calls[0]
    expect(url).toBe("/api/v1/pos/cards/sell")
    expect(body).toMatchObject({ amount: 100, paymentMethod: "CASH", amountTendered: 120, reference: null })
    expect(body.clientKey.length).toBeLessThanOrEqual(40)
    expect(screen.getByText(/shown only once/)).toBeTruthy()
    fireEvent.click(screen.getByText("Done"))
    expect(screen.queryByTestId("card-code")).toBeNull()
    expect(screen.queryByText("GC-7K2M-Q9XD-4T8B")).toBeNull()
  })

  it("does not send a bad sale and says why; warns about a card number in the reference", () => {
    render(<PosGiftCards />)
    fireEvent.change(screen.getByLabelText("Paid by"), { target: { value: "CARD" } })
    fireEvent.change(screen.getByLabelText("Approval or reference"), { target: { value: "4111 1111 1111 1111" } })
    expect(screen.getAllByRole("alert")[0].textContent).toMatch(/card number/)
    fireEvent.change(screen.getByLabelText("Card value (R)"), { target: { value: "50" } })
    fireEvent.click(screen.getByText("Sell card"))
    expect(post).not.toHaveBeenCalled()
  })

  it("says the code cannot be shown again when the server reports a repeat", async () => {
    post.mockResolvedValue({ data: { data: { card: card(), code: null, change: 0, repeat: true, slipNumber: "GCS-000001" } } })
    render(<PosGiftCards />)
    fireEvent.change(screen.getByLabelText("Card value (R)"), { target: { value: "100" } })
    fireEvent.change(screen.getByLabelText("Cash handed over (R)"), { target: { value: "100" } })
    fireEvent.click(screen.getByText("Sell card"))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/cannot be shown again/))
    expect(screen.queryByTestId("card-code")).toBeNull()
  })

  it("shows the server's reason when the sale fails and keeps the form", async () => {
    post.mockRejectedValue({ response: { data: { message: "There is no open cash drawer" } } })
    render(<PosGiftCards />)
    fireEvent.change(screen.getByLabelText("Card value (R)"), { target: { value: "100" } })
    fireEvent.change(screen.getByLabelText("Cash handed over (R)"), { target: { value: "100" } })
    fireEvent.click(screen.getByText("Sell card"))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/no open cash drawer/))
    expect(screen.getByText("Sell card")).toBeTruthy()
  })

  it("looks a card up, shows the balance, and clears the typed code", async () => {
    post.mockResolvedValue({ data: { data: card({ balance: 40 }) } })
    render(<PosGiftCards />)
    const input = screen.getByLabelText("Card code") as HTMLInputElement
    fireEvent.change(input, { target: { value: "GC-7K2M-Q9XD-4T8B" } })
    fireEvent.click(screen.getByText("Look up"))
    await waitFor(() => expect(screen.getByText(/Ready to spend/)).toBeTruthy())
    expect(post.mock.calls[0]).toEqual(["/api/v1/pos/cards/lookup", { code: "GC-7K2M-Q9XD-4T8B" }])
    expect(input.value).toBe("")
  })

  it("clears the typed code even when the lookup is refused", async () => {
    post.mockRejectedValue({ response: { data: { message: "No card matches that code" } } })
    render(<PosGiftCards />)
    const input = screen.getByLabelText("Card code") as HTMLInputElement
    fireEvent.change(input, { target: { value: "GC-AAAA-AAAA-AAAA" } })
    fireEvent.click(screen.getByText("Look up"))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/No card matches/))
    expect(input.value).toBe("")
  })

  it("shows what is owed and raises the alarm when the figures disagree", async () => {
    get.mockResolvedValue({ data: { data: { asAt: "2026-12-17T10:00:00Z", rows: [{ kind: "GIFT_CARD", status: "ACTIVE", cards: 3, balance: 250 }], outstanding: 250, issued: 300,
      redeemed: 50, returned: 0, adjusted: 0, expired: 0, cancelled: 0, expiringIn30Days: 0, dueToExpire: 0, reconciliationDifference: "0.01", cardsOutOfBalance: 0 } } })
    render(<PosGiftCards />)
    fireEvent.click(screen.getByText("Show"))
    await waitFor(() => expect(screen.getByText(/Do not rely on these figures/)).toBeTruthy())
    expect(get.mock.calls[0][0]).toBe("/api/v1/pos/cards/liability")
  })

  it("runs the expiry only after a second confirming click", async () => {
    get.mockResolvedValue({ data: { data: { asAt: "x", rows: [], outstanding: 0, issued: 0, redeemed: 0, returned: 0, adjusted: 0, expired: 0, cancelled: 0, expiringIn30Days: 0, dueToExpire: 5,
      reconciliationDifference: 0, cardsOutOfBalance: 0 } } })
    post.mockResolvedValue({ data: { data: { cardsExpired: 1, amountExpired: 5 } } })
    render(<PosGiftCards />)
    fireEvent.click(screen.getByText("Show"))
    await waitFor(() => expect(screen.getByText(/Expire cards past their date/)).toBeTruthy())
    fireEvent.click(screen.getByText(/Expire cards past their date/))
    expect(post).not.toHaveBeenCalled()
    fireEvent.click(screen.getByText("Yes, expire them"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/pos/cards/expire-due"))
  })
})
