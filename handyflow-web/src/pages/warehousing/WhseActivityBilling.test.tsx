// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import WhseActivityBillingTab from "./WhseActivityBillingTab"
import WhseInvoiceCharges from "./WhseInvoiceCharges"
import { chargePreview, chargeProblem, chargeTotals, parsePrice, parseQuantity, ratedEventsWithoutPrice, rateProblem, splitPrices, switchProblem } from "./activityBillingLogic"

const get = vi.fn(); const post = vi.fn(); const put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: (...a: unknown[]) => put(...a) } }))
let perms: string[] = ["WAREHOUSING_ADMIN"]
vi.mock("../../hooks/usePermission", () => ({
  usePermissions: (list: string[]) => list.some(p => perms.includes(p)), usePermission: (p: string) => perms.includes(p),
}))

describe("activity billing rules", () => {
  it("parses prices and quantities", () => {
    expect(parsePrice("1,5")).toBe(1.5); expect(parsePrice("0")).toBe(0); expect(parsePrice("1.23456")).toBeNull(); expect(parsePrice("-1")).toBeNull(); expect(parsePrice("")).toBeNull()
    expect(parseQuantity("0")).toBeNull(); expect(parseQuantity("2.5")).toBe(2.5); expect(parseQuantity("1.2345")).toBeNull(); expect(parseQuantity("x")).toBeNull()
  })
  it("checks a new price", () => {
    expect(rateProblem("ORDER", "2", "2026-12-24", "2026-12-23", "")).toBeNull()
    expect(rateProblem("ORDER", "2", "2026-12-23", "2026-12-23", "")).toBeNull()
    expect(rateProblem("ORDER", "2", "2026-12-22", "2026-12-23", "")).toContain("past")
    expect(rateProblem("PALLET", "2", "2026-12-24", "2026-12-23", "")).toContain("Choose")
    expect(rateProblem("ORDER", "abc", "2026-12-24", "2026-12-23", "")).toContain("price")
    expect(rateProblem("ORDER", "2", "", "2026-12-23", "")).toContain("starts")
    expect(rateProblem("ORDER", "2", "2026-12-24", "2026-12-23", "x".repeat(301))).toContain("300")
  })
  it("checks a manual charge", () => {
    const ok = ["Labelling pallets", "3", "1.5", "2026-12-23", "2026-12-23"] as const
    expect(chargeProblem(...ok)).toBeNull()
    expect(chargeProblem("abcd", "3", "1", "2026-12-23", "2026-12-23")).toContain("at least 5")
    expect(chargeProblem("x".repeat(201), "3", "1", "2026-12-23", "2026-12-23")).toContain("200")
    expect(chargeProblem("Labelling", "0", "1", "2026-12-23", "2026-12-23")).toContain("quantity")
    expect(chargeProblem("Labelling", "1", "-1", "2026-12-23", "2026-12-23")).toContain("price")
    expect(chargeProblem("Labelling", "1", "1", "2026-12-24", "2026-12-23")).toContain("future")
    expect(chargeProblem("Labelling", "1", "1", "", "2026-12-23")).toContain("day")
  })
  it("previews the amount to two decimals", () => {
    expect(chargePreview("3", "1.5")).toBe(4.5); expect(chargePreview("0.333", "1")).toBe(0.33); expect(chargePreview("", "1")).toBeNull()
  })
  it("needs a reason of five characters to switch", () => { expect(switchProblem("abcd")).not.toBeNull(); expect(switchProblem(" abcde ")).toBeNull() })
  it("splits prices into in force, coming and earlier", () => {
    const r = [{ id: "a", eventType: "ORDER", unitPrice: 1, effectiveFrom: "2026-01-01", note: null }, { id: "b", eventType: "ORDER", unitPrice: 2, effectiveFrom: "2026-06-01", note: null },
      { id: "c", eventType: "ORDER", unitPrice: 3, effectiveFrom: "2027-01-01", note: null }, { id: "d", eventType: "RECEIPT", unitPrice: 9, effectiveFrom: "2026-12-23", note: null }]
    const s = splitPrices(r, "2026-12-23")
    expect(s.inForce.map(x => x.id)).toEqual(["d", "b"]); expect(s.coming.map(x => x.id)).toEqual(["c"]); expect(s.history.map(x => x.id)).toEqual(["a"])
  })
  it("lists events with no price", () => { expect(ratedEventsWithoutPrice(["ORDER", "RECEIPT"])).toEqual(["PALLET_RECEIVED", "ORDER_LINE", "UNIT_PICKED", "CARTON_PACKED"]) })
  it("totals billed and unbilled", () => {
    expect(chargeTotals([{ amount: 0.1, invoiceId: null }, { amount: 0.2, invoiceId: null }, { amount: 5, invoiceId: "i" }])).toEqual({ billed: 5, unbilled: 0.3 })
  })
})

const qc = () => new QueryClient({ defaultOptions: { queries: { retry: false } } })
const charge = (o: Record<string, unknown> = {}) => ({ id: "c1", eventType: "ORDER", eventDate: "2026-12-20", sourceType: "ORDER", sourceId: "o1", quantity: 1, unitPrice: 5, amount: 5, description: null, invoiceId: null, ...o })
const serve = (enabled: boolean, rates: unknown[], charges: unknown[]) => get.mockImplementation(async (u: string) => ({ data: u.endsWith("activity-billing") ? { enabled, rates } : charges }))
const wrap = () => render(<QueryClientProvider client={qc()}><WhseActivityBillingTab clientId="cl1" /></QueryClientProvider>)

describe("activity billing tab", () => {
  beforeEach(() => { get.mockReset(); post.mockReset(); put.mockReset(); perms = ["WAREHOUSING_ADMIN"] })
  afterEach(cleanup)

  it("says it is off, and switching on needs a reason", async () => {
    serve(false, [], []); put.mockResolvedValue({}); wrap()
    await waitFor(() => expect(screen.getByText(/is off for this client/)).toBeTruthy())
    fireEvent.click(screen.getByText("Switch on"))
    const go = screen.getAllByText("Switch on").pop() as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText(/Reason/), { target: { value: "Contract signed" } })
    fireEvent.click(go)
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/warehousing/clients/cl1/activity-billing", { enabled: true, reason: "Contract signed" }))
  })
  it("adds a price with the date and note", async () => {
    serve(true, [], []); post.mockResolvedValue({}); wrap()
    await waitFor(() => expect(screen.getByText("Add a price")).toBeTruthy())
    fireEvent.click(screen.getByText("Add a price"))
    fireEvent.change(screen.getByLabelText(/Price for/), { target: { value: "UNIT_PICKED" } })
    fireEvent.change(screen.getByLabelText(/Price each/), { target: { value: "0,75" } })
    fireEvent.change(screen.getByLabelText(/Starts/), { target: { value: "2099-01-01" } })
    fireEvent.click(screen.getByText("Add price"))
    await waitFor(() => expect(post).toHaveBeenCalled())
    expect(post.mock.calls[0][0]).toBe("/api/v1/warehousing/clients/cl1/activity-rates")
    expect(post.mock.calls[0][1]).toEqual({ eventType: "UNIT_PICKED", unitPrice: 0.75, effectiveFrom: "2099-01-01", note: null })
  })
  it("adds a manual charge only while the switch is on", async () => {
    serve(false, [], []); wrap()
    await waitFor(() => expect(screen.getByText(/is off/)).toBeTruthy())
    expect(screen.queryByText("Add manual charge")).toBeNull()
    cleanup(); serve(true, [], []); post.mockResolvedValue({}); wrap()
    await waitFor(() => expect(screen.getByText("Add manual charge")).toBeTruthy())
    fireEvent.click(screen.getByText("Add manual charge"))
    fireEvent.change(screen.getByLabelText(/What was done/), { target: { value: "Labelling pallets" } })
    fireEvent.change(screen.getByLabelText(/Quantity/), { target: { value: "3" } })
    fireEvent.change(screen.getByLabelText(/Price each/), { target: { value: "1.5" } })
    expect(screen.getByText(/R\s?4,50/)).toBeTruthy()
    fireEvent.click(screen.getByText("Add charge"))
    await waitFor(() => expect(post).toHaveBeenCalled())
    expect(post.mock.calls[0][1]).toMatchObject({ description: "Labelling pallets", quantity: 3, unitPrice: 1.5 })
  })
  it("hides the buttons from people who cannot change prices or charge", async () => {
    perms = ["WAREHOUSING_READ"]; serve(true, [], []); wrap()
    await waitFor(() => expect(screen.getByText(/is on for this client/)).toBeTruthy())
    expect(screen.queryByText("Switch off")).toBeNull(); expect(screen.queryByText("Add a price")).toBeNull(); expect(screen.queryByText("Add manual charge")).toBeNull()
  })
  it("filters the charge list and totals what is not yet invoiced", async () => {
    serve(true, [], [charge({ id: "a", amount: 5 }), charge({ id: "b", amount: 7, invoiceId: "i1", description: "Labelling" })]); wrap()
    await waitFor(() => expect(screen.getByText(/The list shows the newest 500/)).toBeTruthy())
    expect(screen.getByText(/Labelling/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Show charges"), { target: { value: "unbilled" } })
    expect(screen.queryByText(/Labelling/)).toBeNull()
  })
})

describe("invoice charges", () => {
  beforeEach(() => get.mockReset())
  afterEach(cleanup)
  it("lists the charges behind an invoice with a total", async () => {
    get.mockResolvedValue({ data: [charge({ id: "a", amount: 5.1 }), charge({ id: "b", amount: 2.2, description: "Labelling" })] })
    render(<QueryClientProvider client={qc()}><WhseInvoiceCharges invoiceId="i1" invoiceNumber="INV-1" onClose={() => {}} /></QueryClientProvider>)
    await waitFor(() => expect(screen.getByText(/Labelling/)).toBeTruthy())
    expect(get).toHaveBeenCalledWith("/api/v1/warehousing/billing-invoices/i1/activity-charges")
    expect(screen.getByText(/R\s?7,30/)).toBeTruthy()
  })
  it("says so when there are none", async () => {
    get.mockResolvedValue({ data: [] })
    render(<QueryClientProvider client={qc()}><WhseInvoiceCharges invoiceId="i1" invoiceNumber="INV-1" onClose={() => {}} /></QueryClientProvider>)
    await waitFor(() => expect(screen.getByText(/No activity charges/)).toBeTruthy())
  })
})
