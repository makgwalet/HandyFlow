import { describe, it, expect, afterEach, vi, beforeEach } from "vitest"
import { render, screen, cleanup, waitFor, fireEvent } from "@testing-library/react"
import { useState } from "react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import PosCustomerPicker from "./PosCustomerPicker"
import type { CustomerPick } from "./posCustomer"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn() } }))
const get = apiClient.get as unknown as ReturnType<typeof vi.fn>

const smith: CustomerPick = { id: "c1", name: "Smith Hardware", email: "a@b.co.za", phone: null, blocked: false }
const bad: CustomerPick = { id: "c2", name: "Smithers", email: null, phone: "082", blocked: true }

let latest: CustomerPick | null = null
const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
function Host() {
  const [text, setText] = useState("")
  const [picked, setPicked] = useState<CustomerPick | null>(null)
  latest = picked
  return <QueryClientProvider client={qc}><PosCustomerPicker text={text} picked={picked} onText={setText} onPick={setPicked} delayMs={0} /></QueryClientProvider>
}

describe("PosCustomerPicker", () => {
  beforeEach(() => { get.mockReset(); get.mockResolvedValue({ data: { data: [] } }); latest = null })
  afterEach(cleanup)

  it("does not search for one character", async () => {
    render(<Host />)
    fireEvent.change(screen.getByLabelText("Customer"), { target: { value: "S" } })
    await new Promise((r) => setTimeout(r, 30))
    expect(get).not.toHaveBeenCalled()
  })

  it("offers customers from two characters and links the one chosen", async () => {
    get.mockResolvedValue({ data: { data: [smith, bad] } })
    render(<Host />)
    fireEvent.change(screen.getByLabelText("Customer"), { target: { value: "Sm" } })
    await waitFor(() => expect(screen.getByText("Smith Hardware")).toBeTruthy())
    expect(get).toHaveBeenCalledWith("/api/v1/pos/customers/search", { params: { q: "Sm" } })
    fireEvent.click(screen.getByText("Smith Hardware"))
    expect(latest?.id).toBe("c1")
    expect((screen.getByLabelText("Customer") as HTMLInputElement).value).toBe("Smith Hardware")
    expect(screen.getByText(/Linked to CRM customer Smith Hardware/)).toBeTruthy()
  })

  it("drops the link when the name is edited, and when Unlink is pressed", async () => {
    get.mockResolvedValue({ data: { data: [smith] } })
    render(<Host />)
    fireEvent.change(screen.getByLabelText("Customer"), { target: { value: "Sm" } })
    await waitFor(() => screen.getByText("Smith Hardware"))
    fireEvent.click(screen.getByText("Smith Hardware"))
    fireEvent.change(screen.getByLabelText("Customer"), { target: { value: "Smith Hardwar" } })
    expect(latest).toBeNull()
    cleanup(); latest = null
    render(<Host />)
    fireEvent.change(screen.getByLabelText("Customer"), { target: { value: "Sm" } })
    await waitFor(() => screen.getByText("Smith Hardware"))
    fireEvent.click(screen.getByText("Smith Hardware"))
    fireEvent.click(screen.getByLabelText("Unlink customer"))
    expect(latest).toBeNull()
  })

  it("warns about a blocked customer but still lets them be chosen", async () => {
    get.mockResolvedValue({ data: { data: [bad] } })
    render(<Host />)
    fireEvent.change(screen.getByLabelText("Customer"), { target: { value: "Sm" } })
    await waitFor(() => screen.getByText(/Smithers \(blocked\)/))
    fireEvent.click(screen.getByText(/Smithers \(blocked\)/))
    expect(latest?.id).toBe("c2")
    expect(screen.getByRole("alert").textContent).toMatch(/blocked in CRM/)
  })

  it("keeps a typed name working when the search fails", async () => {
    get.mockRejectedValue({ response: { status: 403 } })
    render(<Host />)
    fireEvent.change(screen.getByLabelText("Customer"), { target: { value: "Walk-in Bob" } })
    await waitFor(() => expect(get).toHaveBeenCalled())
    expect((screen.getByLabelText("Customer") as HTMLInputElement).value).toBe("Walk-in Bob")
    expect(latest).toBeNull()
    expect(screen.queryByRole("listbox")).toBeNull()
  })

  it("opens the purchase history of the linked customer and closes it on unlink", async () => {
    get.mockImplementation((url: string) => url.includes("/search")
      ? Promise.resolve({ data: { data: [smith] } })
      : Promise.resolve({ data: { data: { customerId: "c1", salesCount: 0, salesTotal: 0, refundsCount: 0, refundsTotal: 0, netTotal: 0, lastPurchaseAt: null, rows: [], totalRows: 0, page: 0, size: 20 } } }))
    render(<Host />)
    fireEvent.change(screen.getByLabelText("Customer"), { target: { value: "Sm" } })
    await waitFor(() => screen.getByText("Smith Hardware"))
    fireEvent.click(screen.getByText("Smith Hardware"))
    fireEvent.click(screen.getByLabelText("Purchase history"))
    await waitFor(() => expect(screen.getByRole("dialog")).toBeTruthy())
    fireEvent.click(screen.getByLabelText("Unlink customer"))
    expect(screen.queryByRole("dialog")).toBeNull()
  })
})
