import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import ContractorJobPage from "../property-public/ContractorJobPage"
import { contractorPortalApi, type ContractorView } from "../../api/propertyContractorPortal.api"

vi.mock("../../api/propertyContractorPortal.api", () => ({ contractorPortalApi: { open: vi.fn(), quote: vi.fn(), decline: vi.fn(), claim: vi.fn() } }))

const view = (o: Partial<ContractorView> = {}): ContractorView => ({ contractor: "Fix It", property: "Block A", unit: "101", title: "Leaking tap", description: "Kitchen", urgent: false, status: "QUOTING", quoteExcl: null, quoteVat: null,
  claimExcl: null, claimVat: null, claimInvoiceRef: null, claimedAt: null, canQuote: true, canDecline: true, canClaim: false, note: null, ...o })
const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={["/job/tok"]}><Routes><Route path="/job/:token" element={<ContractorJobPage />} /></Routes></MemoryRouter></QueryClientProvider>)

describe("ContractorJobPage", () => {
  afterEach(() => cleanup())
  beforeEach(() => vi.clearAllMocks())

  it("sends a quote", async () => {
    (contractorPortalApi.open as any).mockResolvedValue(view()); (contractorPortalApi.quote as any).mockResolvedValue(view({ status: "QUOTED" }))
    wrap()
    fireEvent.change(await screen.findByLabelText("Amount before VAT"), { target: { value: "1000" } })
    fireEvent.change(screen.getByLabelText("VAT"), { target: { value: "150" } })
    fireEvent.click(screen.getByText("Send quote"))
    await waitFor(() => expect(contractorPortalApi.quote).toHaveBeenCalledWith("tok", { amountExcl: 1000, vat: 150, note: "" }))
  })

  it("needs an invoice number to claim completion", async () => {
    (contractorPortalApi.open as any).mockResolvedValue(view({ status: "APPROVED", canQuote: false, canDecline: false, canClaim: true }))
    wrap()
    fireEvent.change(await screen.findByLabelText("Amount before VAT"), { target: { value: "1000" } })
    expect((screen.getByText("Send claim") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Invoice number"), { target: { value: "INV7" } })
    expect((screen.getByText("Send claim") as HTMLButtonElement).disabled).toBe(false)
  })

  it("shows the problem for a bad link", async () => {
    (contractorPortalApi.open as any).mockRejectedValue(new Error("x"))
    wrap()
    expect(await screen.findByText(/not valid or has expired|x/)).toBeTruthy()
  })
})
