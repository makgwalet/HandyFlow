import { describe, expect, it, vi, beforeEach } from "vitest"
import { cleanup, render, screen, fireEvent, waitFor } from "@testing-library/react"
import { useAuthStore } from "../../store/auth.store"
import { apiClient } from "../../api/client"
import { PosCardActions } from "./PosCardActions"
import type { CardView } from "./posGiftCard"

vi.mock("../../api/client", () => ({ apiClient: { post: vi.fn() } }))
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>
function as(perms: string[]) { useAuthStore.setState({ user: { permissions: perms } as never, isAuthenticated: true }) }
const card: CardView = { id: "k1", kind: "GIFT_CARD", maskedCode: "GC-••••-••••-4T8B", status: "ACTIVE", faceValue: 100, balance: 80, expiresAt: null,
  customerId: null, issuedAt: null, activatedAt: null, spendable: true, problem: null }
beforeEach(() => { post.mockReset(); cleanup() })

describe("PosCardActions", () => {
  it("shows only the buttons the user has the right for", () => {
    as(["POS_CARD_ISSUE"])
    render(<PosCardActions card={card} onChanged={() => {}} />)
    expect(screen.getByRole("button", { name: /Cancel this card/ })).toBeTruthy()
    expect(screen.queryByRole("button", { name: /Replace this card/ })).toBeNull()
  })
  it("asks for a reason before cancelling, then cancels", async () => {
    as(["POS_CARD_ISSUE"])
    const onChanged = vi.fn()
    post.mockResolvedValue({ data: { data: { ...card, status: "CANCELLED", balance: 0 } } })
    render(<PosCardActions card={card} onChanged={onChanged} />)
    fireEvent.click(screen.getByRole("button", { name: /Cancel this card/ }))
    fireEvent.click(screen.getByRole("button", { name: /Confirm cancel/ }))
    expect(screen.getByRole("alert").textContent).toMatch(/Say why/)
    expect(post).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText(/Why is this card being cancelled/), { target: { value: "customer asked" } })
    fireEvent.click(screen.getByRole("button", { name: /Confirm cancel/ }))
    await waitFor(() => expect(onChanged).toHaveBeenCalled())
    expect(post.mock.calls[0][0]).toBe("/api/v1/pos/cards/k1/cancel")
    expect(post.mock.calls[0][1]).toEqual({ reason: "customer asked" })
  })
  it("replaces a card and shows the new code once", async () => {
    as(["POS_CARD_ADJUST"])
    post.mockResolvedValue({ data: { data: { card: { ...card, id: "k2", maskedCode: "GC-••••-••••-7Q2M" }, code: "GC-AAAA-BBBB-7Q2M" } } })
    render(<PosCardActions card={card} onChanged={() => {}} />)
    fireEvent.click(screen.getByRole("button", { name: /Replace this card/ }))
    fireEvent.change(screen.getByLabelText(/Why is this card being replaced/), { target: { value: "lost" } })
    fireEvent.click(screen.getByRole("button", { name: /Confirm replace/ }))
    await waitFor(() => expect(screen.getByText("GC-AAAA-BBBB-7Q2M")).toBeTruthy())
    expect(post.mock.calls[0][0]).toBe("/api/v1/pos/cards/k1/reissue")
  })
  it("shows the server's refusal", async () => {
    as(["POS_CARD_ISSUE"])
    post.mockRejectedValue({ response: { data: { message: "The card could not be cancelled" } } })
    render(<PosCardActions card={card} onChanged={() => {}} />)
    fireEvent.click(screen.getByRole("button", { name: /Cancel this card/ }))
    fireEvent.change(screen.getByLabelText(/Why is this card being cancelled/), { target: { value: "x" } })
    fireEvent.click(screen.getByRole("button", { name: /Confirm cancel/ }))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/could not be cancelled/))
  })
  it("offers nothing on a cancelled card", () => {
    as(["POS_CARD_ISSUE", "POS_CARD_ADJUST"])
    render(<PosCardActions card={{ ...card, status: "CANCELLED" }} onChanged={() => {}} />)
    expect(screen.queryByRole("button")).toBeNull()
  })
})
