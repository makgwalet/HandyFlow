import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import PosDocumentButtons from "./PosDocumentButtons"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>

describe("POS document buttons", () => {
  beforeEach(() => {
    get.mockReset(); post.mockReset()
    ;(URL as unknown as { createObjectURL: unknown }).createObjectURL = vi.fn(() => "blob:x")
    ;(URL as unknown as { revokeObjectURL: unknown }).revokeObjectURL = vi.fn()
    vi.spyOn(window, "open").mockReturnValue(null)
  })
  afterEach(() => { cleanup(); vi.restoreAllMocks() })

  it("asks for the PDF in the chosen format", async () => {
    get.mockResolvedValueOnce({ data: new Uint8Array([1]) })
    render(<PosDocumentButtons transactionId="t1" total={120} />)
    expect(screen.queryByLabelText("Buyer name")).toBeNull()
    fireEvent.click(screen.getByText("PDF (slip)"))
    await waitFor(() => expect(window.open).toHaveBeenCalled())
    expect(get.mock.calls[0][0]).toBe("/api/v1/pos/transactions/t1/pdf")
    expect(get.mock.calls[0][1]).toMatchObject({ params: { format: "SLIP" }, responseType: "blob" })
  })

  it("asks for the buyer over R5 000 and sends what was typed", async () => {
    get.mockResolvedValueOnce({ data: new Uint8Array([1]) })
    render(<PosDocumentButtons transactionId="t1" total={7000} />)
    fireEvent.change(screen.getByLabelText("Buyer name"), { target: { value: " Bob " } })
    fireEvent.change(screen.getByLabelText("Buyer address"), { target: { value: "1 Street" } })
    fireEvent.click(screen.getByText("PDF (A4)"))
    await waitFor(() => expect(get).toHaveBeenCalled())
    expect(get.mock.calls[0][1].params).toEqual({ format: "A4", buyerName: "Bob", buyerAddress: "1 Street" })
  })

  it("does not ask for a buyer when the business is not VAT-registered", () => {
    render(<PosDocumentButtons transactionId="t1" total={7000} vatRegistered={false} />)
    expect(screen.queryByLabelText("Buyer name")).toBeNull()
  })

  it("shows the server's message when it fails", async () => {
    get.mockRejectedValueOnce({ response: { data: { message: "Transaction not found" } } })
    render(<PosDocumentButtons transactionId="t1" total={10} />)
    fireEvent.click(screen.getByText("PDF (A4)"))
    expect(await screen.findByText("Transaction not found")).toBeTruthy()
  })

  it("emails the document to one address, with the buyer typed over R5 000", async () => {
    post.mockResolvedValueOnce({ data: {} })
    render(<PosDocumentButtons transactionId="t1" total={7000} />)
    fireEvent.change(screen.getByLabelText("Buyer name"), { target: { value: "Bob" } })
    fireEvent.click(screen.getByText("Email…"))
    expect((screen.getByText("Send") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Email address"), { target: { value: "bob@example.co.za" } })
    fireEvent.click(screen.getByText("Send"))
    expect(await screen.findByText("Sent to bob@example.co.za")).toBeTruthy()
    expect(post.mock.calls[0][0]).toBe("/api/v1/pos/transactions/t1/pdf/email")
    expect(post.mock.calls[0][1]).toMatchObject({ to: "bob@example.co.za", buyerName: "Bob", format: "A4" })
  })

  it("will not send to two addresses", () => {
    render(<PosDocumentButtons transactionId="t1" total={10} />)
    fireEvent.click(screen.getByText("Email…"))
    fireEvent.change(screen.getByLabelText("Email address"), { target: { value: "a@b.co, c@d.co" } })
    expect((screen.getByText("Send") as HTMLButtonElement).disabled).toBe(true)
  })
})
