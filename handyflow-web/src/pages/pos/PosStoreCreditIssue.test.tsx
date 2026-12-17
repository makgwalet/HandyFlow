import { describe, expect, it, vi, beforeEach } from "vitest"
import { cleanup, render, screen, fireEvent, waitFor } from "@testing-library/react"
import { useAuthStore } from "../../store/auth.store"
import { apiClient } from "../../api/client"
import { PosStoreCreditIssue } from "./PosStoreCreditIssue"

vi.mock("../../api/client", () => ({ apiClient: { post: vi.fn() } }))
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>
function as(perms: string[]) { useAuthStore.setState({ user: { permissions: perms } as never, isAuthenticated: true }) }
beforeEach(() => { post.mockReset(); cleanup() })

describe("PosStoreCreditIssue", () => {
  it("issues the credit and shows the code once", async () => {
    as(["POS_CARD_ISSUE"])
    post.mockResolvedValue({ data: { data: { card: { id: "k", maskedCode: "GC-••••-••••-9ZZZ", balance: 120 }, code: "GC-AAAA-BBBB-9ZZZ", alreadyIssued: false } } })
    render(<PosStoreCreditIssue refundId="r1" refundNumber="R-1" onClose={() => {}} />)
    fireEvent.click(screen.getByRole("button", { name: /Issue credit now/ }))
    await waitFor(() => expect(screen.getByText("GC-AAAA-BBBB-9ZZZ")).toBeTruthy())
    expect(post.mock.calls[0][0]).toBe("/api/v1/pos/cards/store-credit/r1")
  })
  it("offers no button without the right and says who must issue it", () => {
    as(["POS_SELL"])
    render(<PosStoreCreditIssue refundId="r1" refundNumber="R-1" onClose={() => {}} />)
    expect(screen.queryByRole("button", { name: /Issue credit now/ })).toBeNull()
    expect(screen.getByText(/right to issue/)).toBeTruthy()
  })
  it("says so when the code was shown before, and shows a refusal", async () => {
    as(["POS_CARD_ISSUE"])
    post.mockResolvedValueOnce({ data: { data: { card: { id: "k", maskedCode: "GC-••••-••••-9ZZZ", balance: 120 }, code: null, alreadyIssued: true } } })
    render(<PosStoreCreditIssue refundId="r1" refundNumber="R-1" onClose={() => {}} />)
    fireEvent.click(screen.getByRole("button", { name: /Issue credit now/ }))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/cannot be shown again/))
  })
  it("shows the server's reason when refused", async () => {
    as(["POS_CARD_ISSUE"])
    post.mockRejectedValue({ response: { data: { message: "Refund is not store credit" } } })
    render(<PosStoreCreditIssue refundId="r1" refundNumber="R-1" onClose={() => {}} />)
    fireEvent.click(screen.getByRole("button", { name: /Issue credit now/ }))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/not store credit/))
  })
})
