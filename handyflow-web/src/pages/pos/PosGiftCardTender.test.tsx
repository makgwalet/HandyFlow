import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup, waitFor, fireEvent } from "@testing-library/react"
import { useState } from "react"
import PosGiftCardTender from "./PosGiftCardTender"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { post: vi.fn() } }))
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>
const card = (over = {}) => ({ id: "c1", kind: "GIFT_CARD", maskedCode: "GC-••••-••••-4T8B", status: "ACTIVE", faceValue: 100, balance: 40, expiresAt: null, customerId: null,
  issuedAt: null, activatedAt: null, spendable: true, problem: null, ...over })

function Harness({ total = 50 }: { total?: number }) {
  const [code, setCode] = useState(""); const [balance, setBalance] = useState<number | null>(null)
  return <><PosGiftCardTender total={total} code={code} onCode={setCode} balance={balance} onBalance={setBalance} /><span data-testid="state">{code}|{String(balance)}</span></>
}

describe("PosGiftCardTender", () => {
  beforeEach(() => { post.mockReset() })
  afterEach(cleanup)

  it("checks the balance, shows what the card holds and warns when it is less than the total", async () => {
    post.mockResolvedValue({ data: { data: card() } })
    render(<Harness total={50} />)
    fireEvent.change(screen.getByLabelText("Gift card code"), { target: { value: "GC-7K2M-Q9XD-4T8B" } })
    fireEvent.click(screen.getByText("Check balance"))
    await waitFor(() => expect(screen.getByText(/GC-••••-••••-4T8B:/)).toBeTruthy())
    expect(post.mock.calls[0]).toEqual(["/api/v1/pos/cards/lookup", { code: "GC-7K2M-Q9XD-4T8B" }])
    expect(screen.getAllByRole("alert")[0].textContent).toMatch(/holds R 40.00, less than the total R 50.00/)
    expect(screen.getByTestId("state").textContent).toBe("GC-7K2M-Q9XD-4T8B|40")
  })

  it("is quiet when the card covers the sale", async () => {
    post.mockResolvedValue({ data: { data: card({ balance: 80 }) } })
    render(<Harness total={50} />)
    fireEvent.change(screen.getByLabelText("Gift card code"), { target: { value: "GC-7K2M-Q9XD-4T8B" } })
    fireEvent.click(screen.getByText("Check balance"))
    await waitFor(() => expect(screen.getByText(/holds/)).toBeTruthy())
    expect(screen.queryByRole("alert")).toBeNull()
  })

  it("forgets the balance when the code is edited, and treats an unspendable card as holding nothing", async () => {
    post.mockResolvedValue({ data: { data: card({ spendable: false, status: "EXPIRED", problem: "This card has expired" }) } })
    render(<Harness total={10} />)
    fireEvent.change(screen.getByLabelText("Gift card code"), { target: { value: "GC-AAAA-AAAA-AAAA" } })
    fireEvent.click(screen.getByText("Check balance"))
    await waitFor(() => expect(screen.getByText(/This card has expired/)).toBeTruthy())
    expect(screen.getByTestId("state").textContent).toBe("GC-AAAA-AAAA-AAAA|0")
    fireEvent.change(screen.getByLabelText("Gift card code"), { target: { value: "GC-AAAA-AAAA-AAAB" } })
    expect(screen.getByTestId("state").textContent).toBe("GC-AAAA-AAAA-AAAB|null")
  })

  it("shows the server's reason when the check is refused and asks for a code when none is typed", async () => {
    post.mockRejectedValue({ response: { data: { message: "No card matches that code" } } })
    render(<Harness />)
    fireEvent.click(screen.getByText("Check balance"))
    expect(screen.getByRole("alert").textContent).toMatch(/Enter the gift card code/)
    expect(post).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText("Gift card code"), { target: { value: "GC-BBBB-BBBB-BBBB" } })
    fireEvent.click(screen.getByText("Check balance"))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/No card matches/))
  })
})
