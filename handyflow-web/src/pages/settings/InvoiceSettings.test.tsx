// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const get = vi.fn()
const put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), put: (...a: unknown[]) => put(...a), post: vi.fn(), delete: vi.fn(), patch: vi.fn() } }))

import DocumentDefaultsSection from "./DocumentDefaultsSection"
import NumberingSection from "./NumberingSection"

afterEach(cleanup)
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const row = (o: Record<string, unknown> = {}) => ({ documentType: "INVOICE", label: "Invoices", tenantCode: "FPS", typeCode: "INV", prefixOverride: null, padding: 5, includeYear: false, lastUsed: 41, next: 42, preview: "FPS-INV-00042", ...o })

beforeEach(() => vi.clearAllMocks())

describe("default notes", () => {
  beforeEach(() => {
    get.mockResolvedValue({ data: { data: { invoiceNotes: "Pay by EFT.", quoteNotes: null } } })
    put.mockImplementation((_u: string, b: Record<string, unknown>) => Promise.resolve({ data: { data: b } }))
  })
  it("shows what is saved and saves changes", async () => {
    wrap(<DocumentDefaultsSection />)
    const inv = await screen.findByLabelText("Default invoice notes") as HTMLTextAreaElement
    expect(inv.value).toBe("Pay by EFT.")
    fireEvent.change(inv, { target: { value: "  Thank you.  " } })
    fireEvent.change(screen.getByLabelText("Default quote notes"), { target: { value: "Valid 30 days." } })
    fireEvent.click(screen.getByRole("button", { name: "Save default notes" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/invoicing/settings/documents", { invoiceNotes: "Thank you.", quoteNotes: "Valid 30 days." }))
    expect(await screen.findByText(/Default notes saved/)).toBeTruthy()
  })
  it("will not save notes that are too long", async () => {
    wrap(<DocumentDefaultsSection />)
    fireEvent.change(await screen.findByLabelText("Default invoice notes"), { target: { value: "x".repeat(2001) } })
    expect(screen.getByText(/can be at most 2000/)).toBeTruthy()
    expect((screen.getByRole("button", { name: "Save default notes" }) as HTMLButtonElement).disabled).toBe(true)
  })
  it("shows the server's reason when saving fails", async () => {
    put.mockRejectedValue({ response: { data: { message: "No." } } })
    wrap(<DocumentDefaultsSection />)
    await screen.findByLabelText("Default invoice notes")
    fireEvent.click(screen.getByRole("button", { name: "Save default notes" }))
    expect((await screen.findByRole("alert")).textContent).toBe("No.")
  })
})

describe("numbering", () => {
  beforeEach(() => {
    get.mockResolvedValue({ data: { data: [row(), row({ documentType: "QUOTE", label: "Quotes", typeCode: "QT", next: 8, lastUsed: 7, preview: "FPS-QT-00008" })] } })
    put.mockImplementation((_u: string, b: Record<string, any>) => Promise.resolve({ data: { data: row({ typeCode: b.typeCode, padding: b.padding, includeYear: b.includeYear, next: b.nextNumber ?? 42, preview: "FPS-INV-2026-00100" }) } }))
  })
  it("shows each series with its next number and the company code", async () => {
    wrap(<NumberingSection />)
    expect((await screen.findByLabelText("Invoices next number preview")).textContent).toBe("FPS-INV-00042")
    expect(screen.getByLabelText("Quotes next number preview").textContent).toBe("FPS-QT-00008")
    expect(screen.getByText("FPS")).toBeTruthy()
  })
  it("updates the preview as the person types", async () => {
    wrap(<NumberingSection />)
    fireEvent.change(await screen.findByLabelText("Invoices code"), { target: { value: "tax" } })
    fireEvent.change(screen.getByLabelText("Invoices digits"), { target: { value: "6" } })
    fireEvent.click(screen.getByLabelText("Invoices include year"))
    expect(screen.getByLabelText("Invoices next number preview").textContent).toBe(`FPS-TAX-${new Date().getFullYear()}-000042`)
  })
  it("refuses a next number below the one the server will give", async () => {
    wrap(<NumberingSection />)
    fireEvent.change(await screen.findByLabelText("Invoices next number"), { target: { value: "10" } })
    expect(screen.getByText(/cannot go back below 42/)).toBeTruthy()
    expect((screen.getByRole("button", { name: "Save Invoices numbering" }) as HTMLButtonElement).disabled).toBe(true)
  })
  it("sends the next number only when it was changed", async () => {
    wrap(<NumberingSection />)
    fireEvent.change(await screen.findByLabelText("Invoices code"), { target: { value: "TAX" } })
    fireEvent.click(screen.getByRole("button", { name: "Save Invoices numbering" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/invoicing/settings/numbering/INVOICE", { typeCode: "TAX", padding: 5, includeYear: false }))
    fireEvent.change(screen.getByLabelText("Invoices next number"), { target: { value: "100" } })
    fireEvent.click(screen.getByRole("button", { name: "Save Invoices numbering" }))
    await waitFor(() => expect(put).toHaveBeenLastCalledWith("/api/v1/invoicing/settings/numbering/INVOICE", { typeCode: "TAX", padding: 5, includeYear: false, nextNumber: 100 }))
  })
  it("has nothing to save until something changes", async () => {
    wrap(<NumberingSection />)
    await screen.findByLabelText("Invoices code")
    expect((screen.getByRole("button", { name: "Save Invoices numbering" }) as HTMLButtonElement).disabled).toBe(true)
  })
  it("says so when the settings cannot be loaded", async () => {
    get.mockRejectedValue(new Error("x"))
    wrap(<NumberingSection />)
    expect((await screen.findByRole("alert")).textContent).toMatch(/could not be loaded/)
  })
})
