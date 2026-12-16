import { describe, it, expect, afterEach } from "vitest"
import { render, screen, cleanup } from "@testing-library/react"
import PosPaymentsList, { type PaymentRow } from "./PosPaymentsList"

const row = (o: Partial<PaymentRow>): PaymentRow => ({
  id: Math.random().toString(), direction: "SALE", method: "CARD", amount: 100, amountTendered: null, change: 0,
  providerRef: null, status: "CONFIRMED", ...o,
})

describe("PosPaymentsList", () => {
  afterEach(cleanup)

  it("shows nothing for a sale with no records", () => {
    const { container } = render(<PosPaymentsList rows={[]} />)
    expect(container.firstChild).toBeNull()
  })

  it("shows each tender with its reference", () => {
    render(<PosPaymentsList rows={[row({ method: "CASH", amount: 50 }), row({ method: "CARD", providerRef: "AUTH-1" })]} />)
    expect(screen.getByText("Paid by CASH")).toBeTruthy()
    expect(screen.getByText("Paid by CARD (AUTH-1)")).toBeTruthy()
  })

  it("marks refunds and reversed payments", () => {
    render(<PosPaymentsList rows={[row({ direction: "REFUND", method: "CARD", amount: 30 }), row({ status: "REVERSED", method: "EFT" })]} />)
    expect(screen.getByText("Refunded to CARD")).toBeTruthy()
    expect(screen.getByText("Paid by EFT — reversed")).toBeTruthy()
  })
})
