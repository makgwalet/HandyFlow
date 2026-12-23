// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { readFileSync } from "node:fs"
import WhseWavesTab, { type WaveDetail, type WaveSummary } from "./WhseWavesTab"
import { addProblem, progressText, waveProblem } from "./waves.logic"

const get = vi.fn(), post = vi.fn(), del = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), delete: (...a: unknown[]) => del(...a) } }))
let allowed: (p: string) => boolean = () => true
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true,
  usePermissions: (ps: string[], mode: "any" | "all" = "any") => (mode === "all" ? ps.every(allowed) : ps.some(allowed)) }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

const sum = (o: Partial<WaveSummary> = {}): WaveSummary => ({ id: "W1", number: "WVE00001", clientId: "C1", clientName: "Acme", status: "DRAFT", allowPartial: false, notes: null, orders: 2,
  tasksOpen: 0, tasksDone: 0, tasksShort: 0, createdAt: "2026-12-23T10:00:00Z", releasedAt: null, ...o })
const det = (o: Partial<WaveSummary> = {}, over: Partial<WaveDetail> = {}): WaveDetail => ({ summary: sum(o),
  orders: [{ orderId: "O1", orderReference: "SO-1", status: "PENDING", shipToName: "Bob", lines: 1, unitsOrdered: 5 }, { orderId: "O2", orderReference: "SO-2", status: "PENDING", shipToName: null, lines: 2, unitsOrdered: 3 }],
  demand: [{ itemId: "I1", sku: "WID-1", description: "Widget", qtyOrdered: 8 }], pickList: [], ...over })
const released = (): WaveDetail => det({ status: "RELEASED", tasksOpen: 1, tasksDone: 1, tasksShort: 1, releasedAt: "2026-12-23T11:00:00Z" }, { pickList: [
  { itemId: "I1", sku: "WID-1", description: "Widget", lotId: null, lotNumber: null, locationId: "L1", locationCode: "A-01", qty: 8, qtyDone: 3,
    orders: [{ taskId: "T1", orderId: "O1", orderReference: "SO-1", qty: 5, qtyDone: 0, status: "OPEN" }, { taskId: "T2", orderId: "O2", orderReference: "SO-2", qty: 3, qtyDone: 3, status: "DONE" }] },
  { itemId: "I2", sku: "GAD-2", description: null, lotId: "LT", lotNumber: "LOT-9", locationId: "L2", locationCode: "B-01", qty: 2, qtyDone: 0,
    orders: [{ taskId: "T3", orderId: "O1", orderReference: "SO-1", qty: 2, qtyDone: 0, status: "SHORT" }] }] })

function serve(rows: WaveSummary[], detail: WaveDetail) {
  get.mockImplementation(async (url: string) => {
    if (url.includes("/pick-waves/W1")) return { data: detail }
    if (url.includes("/pick-waves")) return { data: rows }
    if (url.endsWith("/clients")) return { data: [{ id: "C1", tradingName: "Acme" }] }
    if (url.includes("/clients/C1/outbound-orders")) return { data: { content: [
      { id: "O1", orderReference: "SO-1", shipToName: "Bob", status: "PENDING", requestedShipDate: "2026-12-30" },
      { id: "O2", orderReference: "SO-2", shipToName: null, status: "PENDING", requestedShipDate: null },
      { id: "O3", orderReference: "SO-3", shipToName: null, status: "PICKING", requestedShipDate: null }] } }
    return { data: [] }
  })
}
beforeEach(() => { get.mockReset(); post.mockReset(); del.mockReset(); allowed = () => true; post.mockResolvedValue({ data: {} }); del.mockResolvedValue({ data: {} }) })
afterEach(cleanup)

describe("wave logic", () => {
  it("checks a new wave", () => {
    expect(waveProblem("", 1)).toMatch(/client/); expect(waveProblem("C1", 0)).toMatch(/at least one/); expect(waveProblem("C1", 1)).toBeNull()
    expect(waveProblem("C1", 50)).toBeNull(); expect(waveProblem("C1", 51)).toMatch(/at most 50/)
  })
  it("checks adding to a draft", () => {
    expect(addProblem(2, 0)).toMatch(/at least one/); expect(addProblem(2, 1)).toBeNull()
    expect(addProblem(49, 1)).toBeNull(); expect(addProblem(49, 2)).toMatch(/at most 50/); expect(addProblem(50, 1)).toMatch(/at most 50/)
  })
  it("words the progress", () => {
    expect(progressText(0, 0, 0)).toBe("No picks yet")
    expect(progressText(1, 1, 0)).toBe("1 of 2 picks done")
    expect(progressText(1, 1, 1)).toBe("1 of 3 picks done, 1 short")
    expect(progressText(0, 0, 2)).toBe("0 of 2 picks done, 2 short")
  })
})

describe("wave list", () => {
  it("lists waves with progress for a released one", async () => {
    serve([sum(), sum({ id: "W2", number: "WVE00002", status: "RELEASED", tasksOpen: 2, tasksDone: 1 })], det())
    wrap(<WhseWavesTab />)
    await screen.findByText("WVE00001")
    expect(screen.getByText("1 of 3 picks done")).toBeTruthy()
    expect(screen.getAllByText("–").length).toBe(1)
    expect(screen.getAllByText("Released").length).toBe(2) // the filter option and the chip
  })
  it("filters by status and shows the empty text", async () => {
    serve([], det())
    wrap(<WhseWavesTab />)
    expect(await screen.findByText(/No waves yet/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "RELEASED" } })
    await waitFor(() => expect(get).toHaveBeenCalledWith("/api/v1/warehousing/pick-waves?status=RELEASED"))
  })
  it("hides New wave without the right", async () => {
    allowed = p => p === "WAREHOUSING_READ"
    serve([], det())
    wrap(<WhseWavesTab />)
    await screen.findByText(/No waves yet/)
    expect(screen.queryByText("New wave")).toBeNull()
  })
})

describe("new wave", () => {
  const open = async () => { serve([], det()); wrap(<WhseWavesTab />); await screen.findByText(/No waves yet/); fireEvent.click(screen.getByText("New wave")); await screen.findByText("Acme") }
  it("offers only pending orders and saves a draft", async () => {
    await open()
    const save = screen.getByRole("button", { name: "Save draft" }) as HTMLButtonElement
    expect(save.disabled).toBe(true); expect(save.title).toMatch(/client/)
    fireEvent.change(document.getElementById("wv-client")!, { target: { value: "C1" } })
    await screen.findByText("SO-1")
    expect(screen.getByText("SO-2")).toBeTruthy()
    expect(screen.queryByText("SO-3")).toBeNull()
    expect(screen.getByText(/ship by 2026-12-30/)).toBeTruthy()
    expect(save.disabled).toBe(true); expect(save.title).toMatch(/at least one/)
    fireEvent.click(screen.getByLabelText(/SO-1/)); fireEvent.click(screen.getByLabelText(/SO-2/))
    fireEvent.click(screen.getByLabelText(/Allow short stock/))
    fireEvent.change(document.getElementById("wv-notes")!, { target: { value: " Morning wave " } })
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/pick-waves", { clientId: "C1", orderIds: ["O1", "O2"], notes: "Morning wave", allowPartial: true }))
  })
  it("sends blank notes as null, short stock off, and unticks on a second click", async () => {
    await open()
    fireEvent.change(document.getElementById("wv-client")!, { target: { value: "C1" } })
    await screen.findByText("SO-1")
    fireEvent.click(screen.getByLabelText(/SO-1/)); fireEvent.click(screen.getByLabelText(/SO-2/)); fireEvent.click(screen.getByLabelText(/SO-2/))
    fireEvent.click(screen.getByRole("button", { name: "Save draft" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/pick-waves", { clientId: "C1", orderIds: ["O1"], notes: null, allowPartial: false }))
  })
  it("reloads the list after saving", async () => {
    await open()
    fireEvent.change(document.getElementById("wv-client")!, { target: { value: "C1" } })
    await screen.findByText("SO-1")
    fireEvent.click(screen.getByLabelText(/SO-1/))
    const before = get.mock.calls.filter(c => String(c[0]).endsWith("/pick-waves")).length
    fireEvent.click(screen.getByRole("button", { name: "Save draft" }))
    await waitFor(() => expect(get.mock.calls.filter(c => String(c[0]).endsWith("/pick-waves")).length).toBeGreaterThan(before))
  })
  it("starts clean when the client changes", async () => {
    await open()
    fireEvent.change(document.getElementById("wv-client")!, { target: { value: "C1" } })
    await screen.findByText("SO-1")
    fireEvent.click(screen.getByLabelText(/SO-1/))
    fireEvent.change(document.getElementById("wv-client")!, { target: { value: "" } })
    fireEvent.change(document.getElementById("wv-client")!, { target: { value: "C1" } })
    await screen.findByText("SO-1")
    expect((screen.getByLabelText(/SO-1/) as HTMLInputElement).checked).toBe(false)
  })
  it("shows the server's refusal", async () => {
    post.mockRejectedValue({ response: { data: { message: "Order SO-1 is already in wave WVE00004." } } })
    await open()
    fireEvent.change(document.getElementById("wv-client")!, { target: { value: "C1" } })
    await screen.findByText("SO-1")
    fireEvent.click(screen.getByLabelText(/SO-1/)); fireEvent.click(screen.getByRole("button", { name: "Save draft" }))
    expect(await screen.findByText(/already in wave WVE00004/)).toBeTruthy()
  })
})

describe("wave detail", () => {
  const open = async (d: WaveDetail) => { serve([d.summary], d); wrap(<WhseWavesTab />); await screen.findByText("WVE00001"); fireEvent.click(screen.getByText("Open")); await screen.findByText("WVE00001 · Acme") }
  it("a draft shows orders and units wanted, and releases", async () => {
    await open(det({ allowPartial: true, notes: "Morning" }))
    expect(screen.getByText("SO-1")).toBeTruthy()
    expect(screen.getByText(/2 lines · 3 units/)).toBeTruthy()
    expect(screen.getByText(/short stock allowed/)).toBeTruthy()
    expect(screen.getByText("Morning")).toBeTruthy()
    expect(screen.getByText("Units wanted")).toBeTruthy()
    expect(screen.getByText(/8 × WID-1/)).toBeTruthy()
    expect(screen.queryByText(/Combined pick list/)).toBeNull()
    fireEvent.click(screen.getByText("Release: start picking every order"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/pick-waves/W1/release"))
  })
  it("tells the stock screens after a release", async () => {
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const spy = vi.spyOn(client, "invalidateQueries")
    serve([sum()], det())
    render(<QueryClientProvider client={client}><WhseWavesTab /></QueryClientProvider>)
    await screen.findByText("WVE00001"); fireEvent.click(screen.getByText("Open")); await screen.findByText("WVE00001 · Acme")
    fireEvent.click(screen.getByText("Release: start picking every order"))
    await waitFor(() => expect(post).toHaveBeenCalled())
    await waitFor(() => expect(spy).toHaveBeenCalledWith({ queryKey: ["whse-outbound-orders"] }))
    expect(spy).toHaveBeenCalledWith({ queryKey: ["whse-client-inventory"] })
  })
  it("reloads the wave after a cancel", async () => {
    await open(det())
    const before = get.mock.calls.filter(c => String(c[0]).includes("/pick-waves/W1")).length
    fireEvent.click(screen.getByText("Cancel wave"))
    await waitFor(() => expect(get.mock.calls.filter(c => String(c[0]).includes("/pick-waves/W1")).length).toBeGreaterThan(before))
  })
  it("shows no progress on a draft", async () => {
    await open(det({ tasksOpen: 2 }))
    expect(screen.queryByText(/picks/)).toBeNull()
    expect(screen.queryByText(/No picks yet/)).toBeNull()
  })
  it("cancels a draft and takes an order out", async () => {
    await open(det())
    fireEvent.click(screen.getByLabelText("Take SO-2 out"))
    await waitFor(() => expect(del).toHaveBeenCalledWith("/api/v1/warehousing/pick-waves/W1/orders/O2"))
    fireEvent.click(screen.getByText("Cancel wave"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/pick-waves/W1/cancel"))
  })
  it("adds pending orders of the same client that are not in the wave yet", async () => {
    const d = det({ orders: 1 }, { orders: [{ orderId: "O1", orderReference: "SO-1", status: "PENDING", shipToName: null, lines: 1, unitsOrdered: 5 }] })
    await open(d)
    await screen.findByText("Add pending orders")
    expect(screen.getByLabelText(/SO-2/)).toBeTruthy()
    expect(screen.queryByLabelText(/SO-1 /)).toBeNull()   // already in the wave: only the order list entry, no tick box
    expect(screen.queryByLabelText(/SO-3/)).toBeNull()     // not pending
    const add = screen.getByRole("button", { name: "Add chosen orders" }) as HTMLButtonElement
    expect(add.disabled).toBe(true); expect(add.title).toMatch(/at least one/)
    fireEvent.click(screen.getByLabelText(/SO-2/))
    expect(add.disabled).toBe(false)
    const before = get.mock.calls.filter(c => String(c[0]).includes("/pick-waves/W1")).length
    fireEvent.click(add)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/pick-waves/W1/orders", { orderIds: ["O2"] }))
    await waitFor(() => expect(get.mock.calls.filter(c => String(c[0]).includes("/pick-waves/W1")).length).toBeGreaterThan(before))
    expect((screen.getByLabelText(/SO-2/) as HTMLInputElement).checked).toBe(false)
  })
  it("unticks an order on a second click and shows the server's refusal when adding", async () => {
    post.mockRejectedValue({ response: { data: { message: "Order SO-2 is already in wave WVE00004." } } })
    await open(det({ orders: 1 }, { orders: [{ orderId: "O1", orderReference: "SO-1", status: "PENDING", shipToName: null, lines: 1, unitsOrdered: 5 }] }))
    await screen.findByText("Add pending orders")
    fireEvent.click(screen.getByLabelText(/SO-2/)); fireEvent.click(screen.getByLabelText(/SO-2/))
    expect((screen.getByRole("button", { name: "Add chosen orders" }) as HTMLButtonElement).disabled).toBe(true)
    fireEvent.click(screen.getByLabelText(/SO-2/)); fireEvent.click(screen.getByRole("button", { name: "Add chosen orders" }))
    expect(await screen.findByText(/already in wave WVE00004/)).toBeTruthy()
  })
  it("offers nothing to add when every pending order is already in the wave, or without the right", async () => {
    await open(det())
    await waitFor(() => expect(get.mock.calls.some(c => String(c[0]).includes("/clients/C1/outbound-orders"))).toBe(true))
    expect(screen.queryByText("Add pending orders")).toBeNull()
    cleanup()
    allowed = p => p === "WAREHOUSING_READ"
    get.mockClear()
    await open(det({ orders: 1 }, { orders: [{ orderId: "O1", orderReference: "SO-1", status: "PENDING", shipToName: null, lines: 1, unitsOrdered: 5 }] }))
    await new Promise(r => setTimeout(r, 50))
    expect(get.mock.calls.some(c => String(c[0]).includes("/clients/C1/outbound-orders"))).toBe(false) // not even asked for
    expect(screen.queryByText("Add pending orders")).toBeNull()
  })
  it("does not offer to take out the last order", async () => {
    await open(det({ orders: 1 }, { orders: [{ orderId: "O1", orderReference: "SO-1", status: "PENDING", shipToName: null, lines: 1, unitsOrdered: 5 }] }))
    expect(screen.queryByLabelText("Take SO-1 out")).toBeNull()
  })
  it("a released wave shows the combined pick list and no actions", async () => {
    await open(released())
    expect(screen.getByText("Combined pick list, in walking order")).toBeTruthy()
    expect(screen.getByText("A-01")).toBeTruthy()
    expect(screen.getByText("3 of 8")).toBeTruthy()
    expect(screen.getByText("LOT-9")).toBeTruthy()
    expect(screen.getByText("SO-2: 3 ✓")).toBeTruthy()
    expect(screen.getByText("SO-1: 5")).toBeTruthy()
    expect(screen.getByText("SO-1: 2 (short)")).toBeTruthy()
    expect(screen.getByText(/Record each pick on its own order/)).toBeTruthy()
    expect(screen.getAllByText(/1 of 3 picks done, 1 short/).length).toBeGreaterThan(0)
    expect(screen.queryByText("Release: start picking every order")).toBeNull()
    expect(screen.queryByText("Cancel wave")).toBeNull()
    expect(screen.queryByText("Units wanted")).toBeNull()
    expect(screen.queryByLabelText("Take SO-1 out")).toBeNull()
  })
  it("a released wave with nothing to pick says so", async () => {
    await open(det({ status: "RELEASED" }))
    expect(screen.getByText("There is nothing to pick.")).toBeTruthy()
  })
  it("a cancelled wave has no actions", async () => {
    await open(det({ status: "CANCELLED" }))
    expect(screen.queryByText("Cancel wave")).toBeNull()
    expect(screen.queryByText("Release: start picking every order")).toBeNull()
    expect(screen.queryByText("Combined pick list, in walking order")).toBeNull()
  })
  it("without the right the draft has no buttons", async () => {
    allowed = p => p === "WAREHOUSING_READ"
    await open(det())
    expect(screen.queryByText("Cancel wave")).toBeNull()
    expect(screen.queryByText("Release: start picking every order")).toBeNull()
    expect(screen.queryByLabelText("Take SO-2 out")).toBeNull()
  })
  it("shows the server's refusal when a release fails", async () => {
    post.mockRejectedValue({ response: { data: { message: "No stock is available for any line of this order, so picking cannot start." } } })
    await open(det())
    fireEvent.click(screen.getByText("Release: start picking every order"))
    expect(await screen.findByText(/No stock is available/)).toBeTruthy()
  })
})

describe("wiring", () => {
  it("is on the page and menu, with the right the server accepts", () => {
    expect(readFileSync("src/pages/warehousing/WarehousingPage.tsx", "utf8")).toContain('case "waves":      return <WhseWavesTab />')
    expect(readFileSync("src/navigation/moduleSections.ts", "utf8")).toContain("{ id: 'waves', label: 'Pick waves', icon: Layers }")
    expect(readFileSync("src/pages/warehousing/whsePermissions.ts", "utf8")).toContain("WHSE_WAVE_WORK = [...WHSE_WORK]")
  })
})
