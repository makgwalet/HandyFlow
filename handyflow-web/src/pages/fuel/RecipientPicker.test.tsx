import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { useState } from "react"
import { RecipientPicker, useRecipientChoices } from "./RecipientPicker"
import { recipientFields, type RecipientKind } from "./recipientOps"

const get = vi.fn()
let modules: Record<string, boolean> = {}
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a) } }))
vi.mock("../../hooks/useModule", () => ({ useModule: (k: string) => ({ on: !!modules[k], isLoading: false }) }))

const ok = (d: unknown) => Promise.resolve({ data: { data: d } })
let last: ReturnType<typeof recipientFields> | null = null

function Harness() {
  const [kind, setKind] = useState<RecipientKind>("OTHER")
  const [id, setId] = useState("")
  const [text, setText] = useState("")
  const r = useRecipientChoices(kind)
  last = recipientFields({ kind, id, text }, r.choices)
  return <RecipientPicker kind={kind} id={id} text={text} choices={r.choices} loading={r.loading} failed={r.failed}
    onKind={k => { setKind(k); setId("") }} onId={setId} onText={setText} inputStyle={{}} labelStyle={{}} />
}
function mount() {
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><Harness /></QueryClientProvider>)
}

describe("RecipientPicker (audit E5)", () => {
  beforeEach(() => { get.mockReset(); last = null; modules = { fleet: true, earthmoving: false } })
  afterEach(cleanup)

  it("offers Fleet vehicle only when Fleet is on, never Machine without Earthmoving", () => {
    mount()
    const opts = Array.from((screen.getByLabelText(/Issued to/) as HTMLSelectElement).options).map(o => o.textContent)
    expect(opts).toEqual(["Fleet vehicle", "Customer", "Someone else"])
  })

  it("picking a vehicle loads the fleet list and sets the vehicle id on the request", async () => {
    get.mockImplementation((url: string) => url.includes("/fleet/vehicles") ? ok([{ id: "v1", registration: "CA 123-456", make: "Isuzu", model: "FTR" }]) : ok([]))
    mount()
    fireEvent.change(screen.getByLabelText(/Issued to/), { target: { value: "VEHICLE" } })
    const pick = await screen.findByLabelText(/Fleet vehicle \*/)
    await waitFor(() => expect(Array.from((pick as HTMLSelectElement).options).map(o => o.value)).toContain("v1"))
    fireEvent.change(pick, { target: { value: "v1" } })
    await waitFor(() => expect(last).toEqual({ vehicleId: "v1", assetId: null, customerId: null, recipientName: "CA 123-456 — Isuzu FTR" }))
  })

  it("a customer comes from the fuel accounts and carries the CRM customer id", async () => {
    get.mockImplementation((url: string) => url.includes("customer-accounts") ? ok([{ id: "acc1", crmCustomerId: "crm1", customerName: "Boer Transport" }, { id: "acc2", crmCustomerId: null, customerName: "Unlinked" }]) : ok([]))
    mount()
    fireEvent.change(screen.getByLabelText(/Issued to/), { target: { value: "CUSTOMER" } })
    const pick = await screen.findByLabelText(/Customer \*/)
    await waitFor(() => expect(Array.from((pick as HTMLSelectElement).options).map(o => o.textContent)).toEqual(["Choose…", "Boer Transport"]))
    fireEvent.change(pick, { target: { value: "crm1" } })
    await waitFor(() => expect(last?.customerId).toBe("crm1"))
  })

  it("someone else is typed text with no id", () => {
    mount()
    fireEvent.change(screen.getByLabelText(/Name \*/), { target: { value: "Farm bakkie" } })
    expect(last).toEqual({ vehicleId: null, assetId: null, customerId: null, recipientName: "Farm bakkie" })
  })

  it("a list that fails to load says so and points to free text", async () => {
    get.mockRejectedValue(new Error("403"))
    mount()
    fireEvent.change(screen.getByLabelText(/Issued to/), { target: { value: "VEHICLE" } })
    expect((await screen.findByRole("alert")).textContent).toMatch(/Someone else/)
  })
})
