import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import SupplierGovernancePanel from "./SupplierGovernancePanel"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>
const post = apiClient.post as unknown as ReturnType<typeof vi.fn>
const wrap = (status: string, onChanged = () => {}) => render(
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <SupplierGovernancePanel supplierId="s1" status={status} onStatusChanged={onChanged} />
  </QueryClientProvider>)

describe("supplier governance", () => {
  beforeEach(() => {
    get.mockReset(); post.mockReset()
    get.mockImplementation((url: string) => {
      if (url.endsWith("/compliance")) return Promise.resolve({ data: { data: { overall: "NON_COMPLIANT", items: [] } } })
      if (url.endsWith("/documents")) return Promise.resolve({ data: { data: [{ id: "d1", docType: "TAX_CLEARANCE", expiryDate: "2027-01-01", status: "VALID", verified: false, hasFile: true }] } })
      return Promise.resolve({ data: { data: [] } })
    })
  })
  afterEach(cleanup)

  it("shows the moves for the status and the compliance result", async () => {
    wrap("ACTIVE")
    expect(await screen.findByText(/Not compliant/)).toBeTruthy()
    expect(screen.getByText("Suspend")).toBeTruthy()
    expect(screen.queryByText("Approve")).toBeNull()
  })

  it("asks for a reason before suspending, then posts it", async () => {
    post.mockResolvedValue({ data: {} })
    const changed = vi.fn()
    wrap("ACTIVE", changed)
    fireEvent.click(await screen.findByText("Suspend"))
    fireEvent.click(screen.getByText(/Confirm suspend/))
    expect(screen.getByText(/Give a reason/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Late tax clearance" } })
    fireEvent.click(screen.getByText(/Confirm suspend/))
    await waitFor(() => expect(changed).toHaveBeenCalled())
    expect(post).toHaveBeenCalledWith("/api/v1/supply-chain/suppliers/s1/suspend", { reason: "Late tax clearance" })
  })

  it("approves a pending supplier without asking for a reason", async () => {
    post.mockResolvedValue({ data: {} })
    wrap("PENDING_APPROVAL")
    fireEvent.click(await screen.findByText("Approve"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/supply-chain/suppliers/s1/approve", { reason: null }))
  })

  it("verifies a document and refuses one with no expiry date when it needs one", async () => {
    post.mockResolvedValue({ data: {} })
    wrap("ACTIVE")
    fireEvent.click(await screen.findByText("Verify"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/supply-chain/suppliers/s1/documents/d1/verify", {}))
    fireEvent.change(screen.getByLabelText("Document type"), { target: { value: "TAX_CLEARANCE" } })
    fireEvent.click(screen.getByText("Add document"))
    expect(screen.getByText(/needs an expiry date/)).toBeTruthy()
  })
})
