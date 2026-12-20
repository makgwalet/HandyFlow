import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"

const post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { post: (...a: unknown[]) => post(...a) } }))

import StockMoveDialog from "./StockMoveDialog"

const props = {
  items: [{ id: "i1", name: "Cement" }], locations: [{ id: "a", name: "Yard" }, { id: "b", name: "Site" }],
  rows: [{ catalogueItemId: "i1", locationId: "a", qtyOnHand: 10, qtyReserved: 2 }],
}
beforeEach(() => { post.mockReset(); post.mockResolvedValue({ data: {} }) })
afterEach(() => cleanup())

function fill(over: { qty?: string; reason?: string } = {}) {
  fireEvent.change(screen.getByLabelText("Item"), { target: { value: "i1" } })
  fireEvent.change(screen.getByLabelText("From location"), { target: { value: "a" } })
  fireEvent.change(screen.getByLabelText("To location"), { target: { value: "b" } })
  fireEvent.change(screen.getByLabelText("Quantity"), { target: { value: over.qty ?? "5" } })
  fireEvent.change(screen.getByLabelText("Reason"), { target: { value: over.reason ?? "Needed on site" } })
}

describe("StockMoveDialog", () => {
  it("shows what is on hand and refuses more than is free", () => {
    render(<StockMoveDialog {...props} onClose={() => {}} onSaved={() => {}} />)
    fill({ qty: "9" })
    expect(screen.getByText(/On hand there: 10 \(2 reserved\)/)).toBeTruthy()
    fireEvent.click(screen.getByText("Save"))
    expect(screen.getByText("Only 8 is available to move from that location")).toBeTruthy()
    expect(post).not.toHaveBeenCalled()
  })
  it("posts a transfer", async () => {
    post.mockResolvedValue({ data: { data: { number: "TRF-00001" } } })
    const onSaved = vi.fn()
    render(<StockMoveDialog {...props} onClose={() => {}} onSaved={onSaved} />)
    fill()
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(onSaved).toHaveBeenCalledWith("Saved as TRF-00001"))
    expect(post).toHaveBeenCalledWith("/api/v1/supply-chain/stock/transfers", expect.objectContaining({ catalogueItemId: "i1", fromLocationId: "a", toLocationId: "b", qty: 5 }))
  })
  it("posts a write-off to the adjustments route", async () => {
    post.mockResolvedValue({ data: { data: { number: "ADJ-00001" } } })
    render(<StockMoveDialog {...props} onClose={() => {}} onSaved={() => {}} />)
    fireEvent.change(screen.getByLabelText("What are you doing"), { target: { value: "WASTE" } })
    fireEvent.change(screen.getByLabelText("Item"), { target: { value: "i1" } })
    fireEvent.change(screen.getByLabelText("From location"), { target: { value: "a" } })
    fireEvent.change(screen.getByLabelText("Quantity"), { target: { value: "1" } })
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Expired" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(post).toHaveBeenCalled())
    expect(post.mock.calls[0][0]).toBe("/api/v1/supply-chain/stock/adjustments")
    expect(post.mock.calls[0][1]).toMatchObject({ kind: "WASTE", toLocationId: null })
  })
  it("shows the server's message when it refuses", async () => {
    post.mockImplementation(async () => { throw Object.assign(new Error("x"), { response: { data: { message: "Only 1 is on hand" } } }) })
    render(<StockMoveDialog {...props} onClose={() => {}} onSaved={() => {}} />)
    fill()
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(screen.getByText(/Only 1 is on hand/)).toBeTruthy())
  })
})
