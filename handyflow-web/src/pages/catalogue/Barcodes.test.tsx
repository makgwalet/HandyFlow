import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import BarcodesTab from "./BarcodesTab"
import { barcodeProblem } from "./catalogue.logic"

const get = vi.fn(), post = vi.fn(), del = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: vi.fn(), delete: (...a: unknown[]) => del(...a) } }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
beforeEach(() => { get.mockReset(); post.mockReset(); del.mockReset(); get.mockResolvedValue({ data: { data: [{ id: "b1", barcode: "CASE-12", note: "Case of 12" }] } }) })
afterEach(cleanup)

describe("extra barcodes", () => {
  it("checks a barcode the way the server does", () => {
    expect(barcodeProblem("5901234123457")).toBeNull()
    expect(barcodeProblem("5901234123458")).toContain("check digit")
    expect(barcodeProblem("ab")).toContain("at least 3")
    expect(barcodeProblem("AB CD")).toContain("spaces")
    expect(barcodeProblem("12345")).toBeNull()
  })

  it("lists, adds and removes", async () => {
    post.mockResolvedValue({ data: { data: {} } }); del.mockResolvedValue({ data: {} })
    wrap(<BarcodesTab itemId="i1" canWrite />)
    expect(await screen.findByText("CASE-12")).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Barcode"), { target: { value: "5901234123457" } })
    fireEvent.change(screen.getByLabelText("Note"), { target: { value: "Each" } })
    fireEvent.click(screen.getByText("Add"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/catalogue/items/i1/barcodes", { barcode: "5901234123457", note: "Each", generate: false }))
    fireEvent.click(screen.getByLabelText("Remove CASE-12"))
    await waitFor(() => expect(del).toHaveBeenCalledWith("/api/v1/catalogue/items/i1/barcodes/b1"))
  })

  it("does not send a bad barcode, and can ask for an in-store one", async () => {
    post.mockResolvedValue({ data: { data: {} } })
    wrap(<BarcodesTab itemId="i1" canWrite />)
    await screen.findByText("CASE-12")
    fireEvent.change(screen.getByLabelText("Barcode"), { target: { value: "5901234123458" } })
    fireEvent.click(screen.getByText("Add"))
    expect(await screen.findByText(/check digit/)).toBeTruthy()
    expect(post).not.toHaveBeenCalled()
    fireEvent.click(screen.getByText("Make an in-store barcode"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/catalogue/items/i1/barcodes", { barcode: undefined, note: undefined, generate: true }))
  })

  it("is read-only without write permission", async () => {
    wrap(<BarcodesTab itemId="i1" canWrite={false} />)
    await screen.findByText("CASE-12")
    expect(screen.queryByText("Add")).toBeNull()
    expect(screen.queryByLabelText("Remove CASE-12")).toBeNull()
  })
})
