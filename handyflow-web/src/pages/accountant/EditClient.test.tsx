import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import EditClientModal from "./EditClientModal"
import { VAT_CATEGORIES, editProblems, changedFields, formFromClient, tcsProblem } from "./vatCategories"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { put: vi.fn().mockResolvedValue({}) } }))

const client = { id: "c1", tradingName: "Acme", vatNumber: "4123456789", vatCategory: "A", yearEndMonth: 2, riskRating: "LOW", tcsPin: null, tcsPinExpiry: null }
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient()}>{ui}</QueryClientProvider>)

describe("vat categories", () => {
  it("lists A to F with A as odd months", () => {
    expect(VAT_CATEGORIES.map(c => c.value)).toEqual(["A", "B", "C", "D", "E", "F"])
    expect(VAT_CATEGORIES[0].label).toContain("Jan")
    expect(VAT_CATEGORIES[1].label).toContain("Feb")
  })
})

describe("edit logic", () => {
  it("flags bad numbers", () => {
    const f = { ...formFromClient(client), taxReferenceNumber: "12", vatNumber: "123", contactEmail: "x" }
    expect(editProblems(f).length).toBe(3)
  })
  it("category needs a vat number", () => {
    expect(editProblems({ ...formFromClient(client), vatNumber: "" })).toContain("A VAT category needs a VAT number.")
  })
  it("sends only what changed", () => {
    const o = formFromClient(client)
    expect(changedFields(o, { ...o, contactPhone: "082" })).toEqual({ contactPhone: "082" })
  })
  it("tcs pin rules", () => {
    expect(tcsProblem("", "")).toBeNull()
    expect(tcsProblem("1", "")).not.toBeNull()
    expect(tcsProblem("1", "2020-01-01", "2026-12-07")).not.toBeNull()
    expect(tcsProblem("1", "2027-01-01", "2026-12-07")).toBeNull()
  })
})

describe("EditClientModal", () => {
  beforeEach(() => vi.clearAllMocks())
  afterEach(() => cleanup())
  it("save is off until something changes, then sends only the change", async () => {
    wrap(<EditClientModal client={client} onClose={() => {}} />)
    const save = screen.getByText("Save changes") as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Contact phone"), { target: { value: "0821234567" } })
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(apiClient.put).toHaveBeenCalledWith("/api/v1/accountant/clients/c1", { contactPhone: "0821234567" }))
  })
  it("warns when the VAT category changes", () => {
    wrap(<EditClientModal client={client} onClose={() => {}} />)
    fireEvent.change(screen.getByLabelText("VAT category"), { target: { value: "C" } })
    expect(screen.getByRole("note").textContent).toContain("rebuilds")
  })
  it("saves the TCS PIN through its own endpoint", async () => {
    wrap(<EditClientModal client={client} onClose={() => {}} />)
    fireEvent.change(screen.getByLabelText("TCS PIN"), { target: { value: "ABC123" } })
    fireEvent.change(screen.getByLabelText("PIN expiry date"), { target: { value: "2099-01-01" } })
    fireEvent.click(screen.getByText("Save changes"))
    await waitFor(() => expect(apiClient.put).toHaveBeenCalledWith("/api/v1/accountant/clients/c1/tcs-pin", { pin: "ABC123", expiry: "2099-01-01" }))
  })
})

describe("returns checkboxes", () => {
  afterEach(() => cleanup())
  it("ticking 'has employees' sends the flag and warns about the calendar", async () => {
    wrap(<EditClientModal client={client} onClose={() => {}} />)
    fireEvent.click(screen.getByLabelText(/Has employees/))
    expect(screen.getByRole("note").textContent).toContain("rebuilds")
    fireEvent.click(screen.getByText("Save changes"))
    await waitFor(() => expect(apiClient.put).toHaveBeenCalledWith("/api/v1/accountant/clients/c1", { payeRegistered: true }))
  })
})
