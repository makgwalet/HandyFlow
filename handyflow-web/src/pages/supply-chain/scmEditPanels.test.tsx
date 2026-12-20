import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import SupplierEditDialog from "./SupplierEditDialog"
import InvoiceCodingPanel from "./InvoiceCodingPanel"
import NewLocationDialog from "./NewLocationDialog"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }))
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>
const put = apiClient.put as unknown as ReturnType<typeof vi.fn>

describe("SC-4b panels", () => {
  beforeEach(() => { post.mockReset(); put.mockReset() })
  afterEach(cleanup)

  it("saves a supplier edit without the status", async () => {
    put.mockResolvedValue({ data: {} })
    const saved = vi.fn()
    render(<SupplierEditDialog supplier={{ id: "s1", name: "Acme", paymentTermsDays: 30 }} onClose={() => {}} onSaved={saved} />)
    fireEvent.change(screen.getByLabelText("Contact name"), { target: { value: "Thabo" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(saved).toHaveBeenCalled())
    expect(put.mock.calls[0][0]).toBe("/api/v1/supply-chain/suppliers/s1")
    expect(put.mock.calls[0][1]).toMatchObject({ name: "Acme", contactName: "Thabo", paymentTermsDays: 30 })
    expect("status" in put.mock.calls[0][1]).toBe(false)
  })

  it("refuses a bad supplier email before calling the server", () => {
    render(<SupplierEditDialog supplier={{ id: "s1", name: "Acme" }} onClose={() => {}} onSaved={() => {}} />)
    fireEvent.change(screen.getByLabelText("Email"), { target: { value: "nope" } })
    fireEvent.click(screen.getByText("Save"))
    expect(screen.getByText(/does not look right/)).toBeTruthy()
    expect(put).not.toHaveBeenCalled()
  })

  it("needs a code before saving invoice coding, then saves it", async () => {
    put.mockResolvedValue({ data: { data: { id: "i1" } } })
    const saved = vi.fn()
    render(<InvoiceCodingPanel invoiceId="i1" onSaved={saved} />)
    fireEvent.click(screen.getByText("Save coding"))
    expect(screen.getByText(/Fill in a department/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Cost centre"), { target: { value: "CC-100" } })
    fireEvent.click(screen.getByText("Save coding"))
    await waitFor(() => expect(saved).toHaveBeenCalled())
    expect(put).toHaveBeenCalledWith("/api/v1/supply-chain/supplier-invoices/i1/coding", { department: null, costCentre: "CC-100", projectRef: null })
  })

  it("adds a stock location", async () => {
    post.mockResolvedValue({ data: {} })
    const saved = vi.fn()
    render(<NewLocationDialog onClose={() => {}} onSaved={saved} />)
    fireEvent.click(screen.getByText("Add location"))
    expect(screen.getByText(/Give the location a name/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Location name"), { target: { value: "Truck 3" } })
    fireEvent.change(screen.getByLabelText("Location type"), { target: { value: "VEHICLE" } })
    fireEvent.click(screen.getByText("Add location"))
    await waitFor(() => expect(saved).toHaveBeenCalled())
    expect(post).toHaveBeenCalledWith("/api/v1/supply-chain/locations", { name: "Truck 3", locationType: "VEHICLE", address: null, isDefault: false })
  })
})
