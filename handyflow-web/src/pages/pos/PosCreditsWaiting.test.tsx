import { describe, expect, it, vi, beforeEach } from "vitest"
import { cleanup, render, screen, fireEvent, waitFor } from "@testing-library/react"
import { useAuthStore } from "../../store/auth.store"
import { apiClient } from "../../api/client"
import { PosCreditsWaiting } from "./PosCreditsWaiting"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>
beforeEach(() => {
  get.mockReset(); post.mockReset(); cleanup()
  useAuthStore.setState({ user: { permissions: ["POS_CARD_ISSUE"] } as never, isAuthenticated: true })
})

describe("PosCreditsWaiting", () => {
  it("lists refunds with no card and issues one", async () => {
    get.mockResolvedValue({ data: { data: [{ refundId: "r1", refundNumber: "REF-7", amount: 80, customerName: "Thandi", at: null }] } })
    post.mockResolvedValue({ data: { data: { card: { id: "k", maskedCode: "GC-••••-••••-9ZZZ", balance: 80 }, code: "GC-AAAA-BBBB-9ZZZ", alreadyIssued: false } } })
    render(<PosCreditsWaiting />)
    await waitFor(() => expect(screen.getByText("REF-7")).toBeTruthy())
    expect(screen.getByText("Thandi")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /Issue…/ }))
    fireEvent.click(screen.getByRole("button", { name: /Issue credit now/ }))
    await waitFor(() => expect(screen.getByText("GC-AAAA-BBBB-9ZZZ")).toBeTruthy())
    expect(post.mock.calls[0][0]).toBe("/api/v1/pos/cards/store-credit/r1")
  })
  it("says so when nothing is waiting", async () => {
    get.mockResolvedValue({ data: { data: [] } })
    render(<PosCreditsWaiting />)
    await waitFor(() => expect(screen.getByText(/Nothing is waiting/)).toBeTruthy())
  })
  it("shows the server's reason when the list cannot load", async () => {
    get.mockRejectedValue({ response: { data: { message: "No access" } } })
    render(<PosCreditsWaiting />)
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/No access/))
  })
})
