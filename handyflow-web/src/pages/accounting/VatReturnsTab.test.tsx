// @vitest-environment jsdom
import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

// Closing a VAT period used to fire at once and fail without a word.
const get = vi.fn(), post = vi.fn(), put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: (...a: unknown[]) => put(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
import VatReturnsTab from "./VatReturnsTab"

const period = { id: "p1", periodStart: "2026-09-01", periodEnd: "2026-10-31", status: "OPEN", outputVat: 1500, inputVat: 500, vatPayable: 1000 }
const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><VatReturnsTab /></QueryClientProvider>)

beforeEach(() => {
  get.mockReset(); post.mockReset(); put.mockReset()
  get.mockResolvedValue({ data: { data: [period] } })
  post.mockResolvedValue({ data: {} })
})
afterEach(cleanup)

describe("VatReturnsTab close", () => {
  it("asks first, showing the figures, and does nothing until confirmed", async () => {
    show()
    fireEvent.click(await screen.findByRole("button", { name: /Close Period/ }))
    const dialog = await screen.findByRole("alertdialog")
    expect(dialog.textContent).toMatch(/Output VAT R\s?1.?500,00|Output VAT R 1/)
    expect(post).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }))
    expect(screen.queryByRole("alertdialog")).toBeNull()
    expect(post).not.toHaveBeenCalled()
  })

  it("closes after confirmation and says so", async () => {
    show()
    fireEvent.click(await screen.findByRole("button", { name: /Close Period/ }))
    fireEvent.click(await screen.findByRole("button", { name: "Close period" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/accounting/vat-periods/p1/close"))
    expect((await screen.findByRole("status")).textContent).toMatch(/is closed/)
  })

  it("shows the server's reason when closing fails", async () => {
    post.mockRejectedValueOnce({ response: { data: { message: "Attach the VAT201 result before closing" } } })
    show()
    fireEvent.click(await screen.findByRole("button", { name: /Close Period/ }))
    fireEvent.click(await screen.findByRole("button", { name: "Close period" }))
    expect((await screen.findByRole("alert")).textContent).toBe("Attach the VAT201 result before closing")
    expect(screen.queryByRole("alertdialog")).toBeNull()
  })

  it("falls back to a plain message when the server gives none", async () => {
    post.mockRejectedValueOnce(new Error("network"))
    show()
    fireEvent.click(await screen.findByRole("button", { name: /Close Period/ }))
    fireEvent.click(await screen.findByRole("button", { name: "Close period" }))
    expect((await screen.findByRole("alert")).textContent).toBe("The VAT period could not be closed.")
  })
})

describe("VatReturnsTab return panel", () => {
  it("opens the VAT201 return of a period and hides it again", async () => {
    get.mockImplementation((url: string) => Promise.resolve({ data: { data: url.endsWith("/vat201")
      ? { periodId: "p1", periodStart: "2026-09-01", periodEnd: "2026-10-31", status: "OPEN", ratePercent: 15, ledgerOutputVat: 1500, ledgerInputVat: 500,
          entries: {}, boxes: {}, problems: [], warnings: [], closeProblems: [], attachedAt: null, closedAt: null }
      : [period] } }))
    show()
    fireEvent.click(await screen.findByRole("button", { name: "VAT201 return" }))
    expect(await screen.findByRole("region", { name: "VAT201 return" })).toBeTruthy()
    expect(get).toHaveBeenCalledWith("/api/v1/accounting/vat-periods/p1/vat201")
    fireEvent.click(screen.getByRole("button", { name: "Hide" }))
    expect(screen.queryByRole("region", { name: "VAT201 return" })).toBeNull()
  })
})
