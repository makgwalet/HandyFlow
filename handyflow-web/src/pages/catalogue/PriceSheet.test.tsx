import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import ImportPanel from "./ImportPanel"
import { priceSheetParams } from "./catalogue.logic"

const get = vi.fn()
let perms = new Set<string>()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: vi.fn(), put: vi.fn(), delete: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: (list: string[]) => list.some(p => perms.has(p)) }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
beforeEach(() => { perms = new Set(["CATALOGUE_EXPORT"]); get.mockReset() })
afterEach(cleanup)

describe("customer price list PDF", () => {
  it("leaves out blank fields and bad dates", () => {
    expect(priceSheetParams("", "excl", "")).toEqual({ vat: "excl" })
    expect(priceSheetParams("l1", "incl", "2026-12-31")).toEqual({ vat: "incl", listId: "l1", validUntil: "2026-12-31" })
    expect(priceSheetParams("", "excl", "31/12/2026")).toEqual({ vat: "excl" })
  })

  it("asks the server for the PDF with the chosen options", async () => {
    get.mockImplementation((url: string) => url.endsWith("/price-lists")
      ? Promise.resolve({ data: { data: [{ id: "l1", name: "Trade" }] } })
      : Promise.resolve({ data: new Blob(["%PDF"]) }))
    wrap(<ImportPanel />)
    fireEvent.change(await screen.findByLabelText("Prices"), { target: { value: "incl" } })
    fireEvent.click(screen.getByText("Download price list"))
    await waitFor(() => expect(get).toHaveBeenCalledWith("/api/v1/catalogue/price-list.pdf", { params: { vat: "incl" }, responseType: "blob" }))
  })

  it("is hidden from people who cannot export", () => {
    perms = new Set()
    get.mockImplementation(() => Promise.resolve({ data: { data: [] } }))
    wrap(<ImportPanel />)
    expect(screen.queryByText("Download price list")).toBeNull()
  })
})
