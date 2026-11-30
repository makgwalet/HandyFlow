import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const get = vi.fn()
const post = vi.fn()
vi.mock("axios", () => ({ default: { create: () => ({ get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a) }) } }))

import { PublicQuotePage } from "./PublicQuotePage"

const quote = {
  quoteNumber: "MKP-QUO-00088", status: "SENT", companyName: "Mokoena Plumbing", title: "Geyser replacement", subtotal: 100, vatTotal: 15, total: 115,
  expiresAt: "2026-12-20T10:00:00Z", actionable: true, clientName: "Thandeka Properties", notes: "Price valid for stock on hand.",
  contactEmail: "sales@mokoena.example", contactPhone: "011 555 0142",
  lineItems: [{ description: "Kwikot geyser", unit: "each", quantity: 1, unitPrice: 100, vatRate: 15, lineTotal: 100 }],
}

function show() {
  return render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={["/q/abc-123"]}><Routes><Route path="/q/:token" element={<PublicQuotePage />} /></Routes></MemoryRouter>
    </QueryClientProvider>)
}

beforeEach(() => { get.mockReset(); post.mockReset(); get.mockResolvedValue({ data: { data: quote } }) })
afterEach(cleanup)

describe("public quote page", () => {
  it("shows the quote, its lines, notes and the supplier's contact details", async () => {
    show()
    expect(await screen.findByText("Mokoena Plumbing")).toBeTruthy()
    expect(screen.getByText("MKP-QUO-00088")).toBeTruthy()
    expect(screen.getByText("Kwikot geyser")).toBeTruthy()
    expect(screen.getByText("Price valid for stock on hand.")).toBeTruthy()
    expect(screen.getByText(/sales@mokoena.example/)).toBeTruthy()
    expect(get).toHaveBeenCalledWith("/api/v1/portal/quotes/abc-123")
  })

  it("will not accept until a name is typed, then sends it", async () => {
    post.mockResolvedValue({ data: { data: { ...quote, status: "ACCEPTED", actionable: false, acceptedByName: "Thandeka Dlamini" } } })
    show()
    const button = (await screen.findByText("Accept quote")).closest("button") as HTMLButtonElement
    expect(button.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Your full name"), { target: { value: "  Thandeka   Dlamini " } })
    expect(button.disabled).toBe(false)
    fireEvent.click(button)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/portal/quotes/abc-123/accept", { name: "Thandeka Dlamini" }))
    expect(await screen.findByText(/Accepted by Thandeka Dlamini/)).toBeTruthy()
    expect(screen.queryByText("Accept quote")).toBeNull()
  })

  it("declines with an optional reason", async () => {
    post.mockResolvedValue({ data: { data: { ...quote, status: "REJECTED", actionable: false, rejectionReason: "Too expensive" } } })
    show()
    fireEvent.click((await screen.findByText("Decline")).closest("button")!)
    fireEvent.change(screen.getByLabelText("Reason (optional)"), { target: { value: "Too expensive" } })
    fireEvent.click(screen.getByText("Decline quote"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/portal/quotes/abc-123/reject", { reason: "Too expensive" }))
    expect(await screen.findByText(/Reason given: Too expensive/)).toBeTruthy()
  })

  it("shows the server's message when accepting fails", async () => {
    post.mockRejectedValue({ response: { status: 409, data: { message: "This quote can no longer be actioned online." } } })
    show()
    fireEvent.change(await screen.findByLabelText("Your full name"), { target: { value: "Thandeka" } })
    fireEvent.click(screen.getByText("Accept quote"))
    expect((await screen.findByRole("alert")).textContent).toMatch(/no longer be actioned/)
  })

  it("offers no buttons on an expired quote and says who to contact", async () => {
    get.mockResolvedValue({ data: { data: { ...quote, status: "SENT", actionable: false } } })
    show()
    expect(await screen.findByText(/no longer valid/)).toBeTruthy()
    expect(screen.queryByText("Accept quote")).toBeNull()
  })

  it("explains a dead link instead of showing a blank page", async () => {
    get.mockRejectedValue({ response: { status: 404 } })
    show()
    expect(await screen.findByText(/isn't valid/)).toBeTruthy()
  })

  it("hides the VAT row when the quote has no VAT", async () => {
    get.mockResolvedValue({ data: { data: { ...quote, vatTotal: 0, total: 100 } } })
    show()
    await screen.findByText("Mokoena Plumbing")
    expect(screen.queryByText("VAT")).toBeNull()
    expect(screen.getByText("Subtotal")).toBeTruthy()
  })
})
