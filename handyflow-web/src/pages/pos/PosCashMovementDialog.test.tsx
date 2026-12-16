import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import PosCashMovementDialog from "./PosCashMovementDialog"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>

function show(onRecorded = vi.fn()) {
  render(<PosCashMovementDialog sessionId="s1" onClose={() => {}} onRecorded={onRecorded} />)
  return onRecorded
}
const amountBox = () => screen.getByLabelText(/Amount/) as HTMLInputElement

describe("PosCashMovementDialog", () => {
  beforeEach(() => { get.mockReset(); post.mockReset(); get.mockResolvedValue({ data: { data: [] } }) })
  afterEach(cleanup)

  it("lists what is already recorded, with the sign and who did it", async () => {
    get.mockResolvedValue({ data: { data: [
      { id: "a", type: "DROP", amount: 300, createdByName: "Ann" },
      { id: "b", type: "PAID_OUT", amount: 40, reason: "cleaner" },
      { id: "c", type: "PAID_IN", amount: 100 }] } })
    show()
    await screen.findByText(/Drop to safe \(Ann\)/)
    expect(screen.getByText(/Paid out — cleaner/)).toBeTruthy()
    expect(screen.getAllByText(/^[+−]/).map((e) => e.textContent?.[0])).toEqual(["−", "−", "+"])
  })

  it("sends the entry with a client key and refreshes", async () => {
    post.mockResolvedValue({ data: {} })
    const recorded = show()
    fireEvent.change(amountBox(), { target: { value: "300" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(recorded).toHaveBeenCalled())
    const [url, body] = post.mock.calls[0]
    expect(url).toBe("/api/v1/pos/cash-sessions/s1/movements")
    expect(body).toMatchObject({ type: "DROP", amount: 300, reason: null })
    expect(typeof body.clientKey).toBe("string")
    expect(amountBox().value).toBe("")
  })

  it("keeps the same key when a save fails, so a retry cannot record twice", async () => {
    post.mockRejectedValueOnce({ response: { data: { message: "There is not that much cash in the drawer to take out" } } }).mockResolvedValue({ data: {} })
    show()
    fireEvent.change(amountBox(), { target: { value: "9999" } })
    fireEvent.click(screen.getByText("Save"))
    await screen.findByText("There is not that much cash in the drawer to take out")
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(post).toHaveBeenCalledTimes(2))
    expect(post.mock.calls[1][1].clientKey).toBe(post.mock.calls[0][1].clientKey)
  })

  it("will not save a paid-out without a reason, or a bad amount", () => {
    show()
    fireEvent.change(screen.getByDisplayValue("Drop to safe"), { target: { value: "PAID_OUT" } })
    fireEvent.change(amountBox(), { target: { value: "40" } })
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText(/Paid out for/), { target: { value: "cleaner" } })
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(false)
    fireEvent.change(amountBox(), { target: { value: "1.005" } })
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    expect(post).not.toHaveBeenCalled()
  })
})
