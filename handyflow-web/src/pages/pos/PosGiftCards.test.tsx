import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup, waitFor, fireEvent } from "@testing-library/react"
import PosGiftCards from "./PosGiftCards"
import { apiClient } from "../../api/client"
import { useAuthStore } from "../../store/auth.store"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }))
vi.mock("./PosCreditsWaiting", () => ({ PosCreditsWaiting: () => null }))   // has its own tests; keeps this file's GET calls to the panels it covers
const put = apiClient.put as unknown as ReturnType<typeof vi.fn>
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>

function as(permissions: string[]) { useAuthStore.setState({ user: { permissions } as never, isAuthenticated: true }) }
const card = (over = {}) => ({ id: "c1", kind: "GIFT_CARD", maskedCode: "GC-••••-••••-4T8B", status: "ACTIVE", faceValue: 100, balance: 100, expiresAt: null,
  customerId: null, issuedAt: null, activatedAt: null, spendable: true, problem: null, ...over })

describe("PosGiftCards", () => {
  beforeEach(() => { get.mockReset(); post.mockReset(); put.mockReset(); as(["POS_CARD_ISSUE", "POS_SELL"]) })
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

  it("lists waiting balance changes and approves one, saying nothing is in the accounts yet", async () => {
    as(["POS_CARD_ADJUST"])
    const row = { id: "a1", cardId: "c1", maskedCode: "GC-••••-••••-4T8B", change: -20, reason: "Till error", status: "PENDING", requestedBy: "Ann", requestedAt: "2026-12-17T08:00:00Z",
      decidedBy: null, decidedAt: null, decisionNote: null }
    get.mockResolvedValueOnce({ data: { data: [row] } }).mockResolvedValue({ data: { data: [] } })
    post.mockResolvedValue({ data: { data: { ...row, status: "APPROVED" } } })
    render(<PosGiftCards />)
    await waitFor(() => expect(screen.getByText(/Till error/)).toBeTruthy())
    fireEvent.click(screen.getByText("Approve"))
    await waitFor(() => expect(screen.getByRole("status").textContent).toMatch(/nothing is posted to the accounts/))
    expect(post.mock.calls[0][0]).toBe("/api/v1/pos/cards/adjustments/a1/approve")
    await waitFor(() => expect(screen.getByText("Nothing is waiting.")).toBeTruthy())
  })

  it("will not refuse a request without a note, and shows the server's reason when the same person tries to approve", async () => {
    as(["POS_CARD_ADJUST"])
    const row = { id: "a1", cardId: "c1", maskedCode: null, change: 5, reason: "Gift", status: "PENDING", requestedBy: "Me", requestedAt: "2026-12-17T08:00:00Z", decidedBy: null, decidedAt: null, decisionNote: null }
    get.mockResolvedValue({ data: { data: [row] } })
    post.mockRejectedValue({ response: { data: { message: "Someone else must approve a balance adjustment" } } })
    render(<PosGiftCards />)
    await waitFor(() => expect(screen.getByText("Approve")).toBeTruthy())
    fireEvent.click(screen.getByText("Refuse"))
    expect(screen.getByRole("alert").textContent).toMatch(/Say why it is refused/)
    expect(post).not.toHaveBeenCalled()
    fireEvent.click(screen.getByText("Approve"))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/Someone else must approve/))
  })

  it("asks to change a looked-up card's balance, with nothing changing until approved", async () => {
    as(["POS_CARD_ADJUST", "POS_SELL"])
    get.mockResolvedValue({ data: { data: [] } })
    post.mockResolvedValueOnce({ data: { data: card() } }).mockResolvedValue({ data: { data: {} } })
    render(<PosGiftCards />)
    fireEvent.change(screen.getByLabelText("Card code"), { target: { value: "GC-7K2M-Q9XD-4T8B" } })
    fireEvent.click(screen.getByText("Look up"))
    await waitFor(() => expect(screen.getByText("Ask to change this balance…")).toBeTruthy())
    fireEvent.click(screen.getByText("Ask to change this balance…"))
    fireEvent.change(screen.getByLabelText("Change (R, minus to take off)"), { target: { value: "-20" } })
    fireEvent.click(screen.getByText("Send for approval"))
    expect(screen.getByRole("alert").textContent).toMatch(/Say why/)
    fireEvent.change(screen.getByLabelText("Why"), { target: { value: "Till error" } })
    fireEvent.click(screen.getByText("Send for approval"))
    await waitFor(() => expect(screen.getByText(/Nothing has changed/)).toBeTruthy())
    expect(post.mock.calls[1]).toEqual(["/api/v1/pos/cards/c1/adjustments", { change: -20, reason: "Till error" }])
  })

  it("loads the settings, refuses turning cards on without lock numbers, and saves a good form", async () => {
    as(["POS_ADMIN"])
    get.mockResolvedValue({ data: { data: { enabled: false, lockFailures: null, lockMinutes: null, maxSingle: null, maxDaily: null, expiryMonths: null } } })
    put.mockResolvedValue({ data: { data: {} } })
    render(<PosGiftCards />)
    await waitFor(() => expect((screen.getByText("Save settings") as HTMLButtonElement).disabled).toBe(false))
    fireEvent.click(screen.getByLabelText("Gift cards are on"))
    fireEvent.click(screen.getByText("Save settings"))
    expect(screen.getByRole("alert").textContent).toMatch(/before turning gift cards on/)
    expect(put).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText("Wrong codes before a lock"), { target: { value: "5" } })
    fireEvent.change(screen.getByLabelText("Lock lasts (minutes)"), { target: { value: "15" } })
    fireEvent.click(screen.getByText("Save settings"))
    await waitFor(() => expect(screen.getByText("Saved.")).toBeTruthy())
    expect(put.mock.calls[0]).toEqual(["/api/v1/pos/cards/settings", { enabled: true, lockFailures: 5, lockMinutes: 15, maxSingle: null, maxDaily: null, expiryMonths: null }])
  })

  it("shows the adjustment queue and settings only to those who hold the rights", () => {
    as(["POS_CARD_ISSUE"])
    get.mockResolvedValue({ data: { data: [] } })
    render(<PosGiftCards />)
    expect(screen.queryByText("Balance changes waiting for approval")).toBeNull()
    expect(screen.queryByText("Gift card settings")).toBeNull()
  })
})
