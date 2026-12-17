import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup, waitFor, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import PosAttentionBanner, { attentionText } from "./PosAttentionBanner"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>

function show() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><PosAttentionBanner /></QueryClientProvider>)
}

describe("attentionText", () => {
  it("is empty for none, singular for one, plural for more", () => {
    expect(attentionText(0)).toBe("")
    expect(attentionText(1)).toBe("1 closed session was not posted to the ledger.")
    expect(attentionText(3)).toBe("3 closed sessions were not posted to the ledger.")
  })
})

describe("PosAttentionBanner", () => {
  beforeEach(() => { get.mockReset(); post.mockReset() })
  afterEach(cleanup)

  it("shows nothing when nothing failed", async () => {
    get.mockResolvedValue({ data: { data: [] } })
    const { container } = show()
    await waitFor(() => expect(get).toHaveBeenCalled())
    expect(container.firstChild).toBeNull()
  })

  it("shows nothing when the server refuses (not a manager)", async () => {
    get.mockRejectedValue({ response: { status: 403 } })
    const { container } = show()
    await waitFor(() => expect(get).toHaveBeenCalled())
    expect(container.firstChild).toBeNull()
  })

  it("lists failed sessions with the reason and posts again", async () => {
    get.mockResolvedValueOnce({ data: { data: [{ id: "s1", sessionNumber: "SES00009", journalError: "account 4000 is not in the chart" }] } })
      .mockResolvedValue({ data: { data: [] } })
    post.mockResolvedValue({ data: {} })
    show()
    await screen.findByText("1 closed session was not posted to the ledger.")
    fireEvent.click(screen.getByText("Review"))
    expect(screen.getByText("SES00009")).toBeTruthy()
    expect(screen.getByText("account 4000 is not in the chart")).toBeTruthy()
    fireEvent.click(screen.getByText("Post again"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/pos/cash-sessions/s1/repost-journal"))
    await waitFor(() => expect(screen.queryByRole("alert")).toBeNull())
  })

  it("says plainly when a session has no posting record at all", async () => {
    get.mockResolvedValue({ data: { data: [{ id: "s2", sessionNumber: "SES00031", journalStatus: null, journalError: null }] } })
    show()
    fireEvent.click(await screen.findByText("Review"))
    expect(screen.getByText("No record that this session was ever posted.")).toBeTruthy()
  })

  it("does not add that note when the session failed with a reason", async () => {
    get.mockResolvedValue({ data: { data: [{ id: "s1", sessionNumber: "SES00009", journalStatus: "FAILED", journalError: "no account" }] } })
    show()
    fireEvent.click(await screen.findByText("Review"))
    expect(screen.queryByText("No record that this session was ever posted.")).toBeNull()
  })

  it("shows the server's message when posting again fails", async () => {
    get.mockResolvedValue({ data: { data: [{ id: "s1", sessionNumber: "SES00009" }] } })
    post.mockRejectedValue({ response: { data: { message: "Only a closed session can be posted" } } })
    show()
    fireEvent.click(await screen.findByText("Review"))
    fireEvent.click(screen.getByText("Post again"))
    await screen.findByText("Only a closed session can be posted")
  })
})
