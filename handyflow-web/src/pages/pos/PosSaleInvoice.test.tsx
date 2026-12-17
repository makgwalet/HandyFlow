import { describe, expect, it, vi, beforeEach } from "vitest"
import { cleanup, render, screen, fireEvent, waitFor } from "@testing-library/react"
import { useAuthStore } from "../../store/auth.store"
import { apiClient } from "../../api/client"
import { PosSaleInvoice } from "./PosSaleInvoice"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>
const money = (n: number) => `R${n.toFixed(2)}`
function as(p: string[]) { useAuthStore.setState({ user: { permissions: p } as never, isAuthenticated: true }) }
beforeEach(() => { get.mockReset(); cleanup() })

describe("PosSaleInvoice", () => {
  it("shows nothing without POS_MANAGE", () => {
    as(["POS_SELL"])
    render(<PosSaleInvoice saleId="s1" money={money} />)
    expect(screen.queryByRole("button")).toBeNull()
  })
  it("reads the invoice when asked", async () => {
    as(["POS_MANAGE"])
    get.mockResolvedValue({ data: { data: { saleId: "s1", transactionNumber: "T1", state: "CREATED", invoiceNumber: "INV-7", invoiceStatus: "ISSUED", invoiceTotal: 23, paid: 10, credited: 3, owing: 10, note: null } } })
    render(<PosSaleInvoice saleId="s1" money={money} />)
    expect(get).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole("button", { name: /Invoice status/ }))
    await waitFor(() => expect(screen.getByRole("status").textContent).toBe("Invoice INV-7 · Issued · R10.00 still owed"))
    expect(get.mock.calls[0][0]).toBe("/api/v1/pos/transactions/s1/invoice")
  })
  it("shows the server's reason on a refusal", async () => {
    as(["POS_MANAGE"])
    get.mockRejectedValue({ response: { data: { message: "Sale not found" } } })
    render(<PosSaleInvoice saleId="s1" money={money} />)
    fireEvent.click(screen.getByRole("button", { name: /Invoice status/ }))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toMatch(/Sale not found/))
  })
})
