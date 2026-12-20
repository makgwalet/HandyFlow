import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import ReceiveGoodsDialog from "./ReceiveGoodsDialog"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn() } }))
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>
const lines = [{ id: "l1", itemName: "Cement", qtyOrdered: 10, qtyReceived: 4 }, { id: "l2", itemName: "Sand", qtyOrdered: 5, qtyReceived: 5 }]
const locs = [{ id: "loc1", name: "Main store" }]
const open = (over: Partial<{ onDone: () => void }> = {}) =>
  render(<ReceiveGoodsDialog poId="po1" orderNumber="PO-00001" lines={lines} locations={locs} onClose={() => {}} onDone={over.onDone ?? (() => {})} />)

describe("receive goods", () => {
  beforeEach(() => { post.mockReset() })
  afterEach(cleanup)

  it("shows only the lines still to come, filled with the outstanding quantity", () => {
    open()
    expect(screen.getByText("Cement")).toBeTruthy()
    expect(screen.queryByText("Sand")).toBeNull()
    expect((screen.getByLabelText("Receiving Cement") as HTMLInputElement).value).toBe("6")
  })

  it("creates the receipt then posts the lines", async () => {
    const done = vi.fn()
    post.mockResolvedValueOnce({ data: { data: { id: "gr1" } } }).mockResolvedValueOnce({ data: { data: { id: "gr1" } } })
    open({ onDone: done })
    fireEvent.change(screen.getByLabelText("Receiving Cement"), { target: { value: "5" } })
    fireEvent.change(screen.getByLabelText("Delivery note"), { target: { value: "DN-7" } })
    fireEvent.click(screen.getByText("Receive goods"))
    await waitFor(() => expect(done).toHaveBeenCalled())
    expect(post.mock.calls[0][0]).toBe("/api/v1/supply-chain/goods-receipts")
    expect(post.mock.calls[0][1]).toMatchObject({ purchaseOrderId: "po1", receivedToLocation: "loc1", deliveryNoteRef: "DN-7" })
    expect(post.mock.calls[1][0]).toBe("/api/v1/supply-chain/goods-receipts/gr1/post")
    expect(post.mock.calls[1][1]).toEqual([{ poLineId: "l1", qtyReceived: 5, qtyRejected: 0, rejectionReason: null }])
  })

  it("stops an over-delivery before calling the server", () => {
    open()
    fireEvent.change(screen.getByLabelText("Receiving Cement"), { target: { value: "9" } })
    fireEvent.click(screen.getByText("Receive goods"))
    expect(screen.getByText(/only 6 still to come/)).toBeTruthy()
    expect(post).not.toHaveBeenCalled()
  })

  it("warns when the receipt was created but could not be posted", async () => {
    post.mockResolvedValueOnce({ data: { data: { id: "gr1" } } }).mockRejectedValueOnce({ response: { data: { message: "No receipt line had a quantity" } } })
    open()
    fireEvent.click(screen.getByText("Receive goods"))
    expect(await screen.findByText(/A draft receipt was created/)).toBeTruthy()
  })
})
