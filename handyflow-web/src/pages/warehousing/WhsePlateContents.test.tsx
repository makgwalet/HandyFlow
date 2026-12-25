// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { readFileSync } from "node:fs"
import { PlateContents, type PlateContentsData, type PlateLine } from "./PlateContents"
import { addProblem, moveChoices, moveProblem, parseQty, qtyProblem, stockChoices } from "./plateStock.logic"

const get = vi.fn(), post = vi.fn(), put = vi.fn(), del = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: (...a: unknown[]) => put(...a), delete: (...a: unknown[]) => del(...a) } }))
let allowed: (p: string) => boolean = () => true
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true,
  usePermissions: (ps: string[], mode: "any" | "all" = "any") => (mode === "all" ? ps.every(allowed) : ps.some(allowed)) }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

const line = (o: Partial<PlateLine> = {}): PlateLine => ({ inventoryId: "V1", itemId: "I1", sku: "WID-1", description: "Widget", locationId: "L1", locationCode: "A-01", status: "AVAILABLE",
  qtyOnPlate: 4, onHand: 10, onAllPlates: 4, shortOnHand: false, ...o })
const plateData = (o: Partial<PlateContentsData> = {}): PlateContentsData => ({ plateId: "P1", plateNumber: "LP0000000001", plateStatus: "ISSUED", warehouseId: "W1", warehouseCode: "JHB",
  locationId: "L1", locationCode: "A-01", lines: [line()], ...o })
const stockRows = [
  { id: "V1", itemId: "I1", locationId: "L1", qtyOnHand: 10, status: "AVAILABLE" },
  { id: "V2", itemId: "I2", locationId: "L1", qtyOnHand: 5, status: "QUARANTINE" },
  { id: "V3", itemId: "I1", locationId: "L2", qtyOnHand: 7, status: "AVAILABLE" },
  { id: "V4", itemId: "I2", locationId: "L1", qtyOnHand: 0, status: "AVAILABLE" },
  { id: "V5", itemId: "I1", locationId: "L3", qtyOnHand: 9, status: "AVAILABLE" },
]
function serve(data: PlateContentsData = plateData()) {
  get.mockImplementation(async (url: string) => {
    if (url.includes("/plate-stock/")) return { data }
    if (url.endsWith("/clients")) return { data: [{ id: "C1", tradingName: "Acme" }, { id: "C2", tradingName: "Beta" }] }
    if (url.includes("/clients/C2/")) return { data: [] }
    if (url.includes("/locations")) return { data: [{ id: "L1", code: "A-01", active: true }, { id: "L2", code: "A-02", active: true }, { id: "L3", code: "X-OFF", active: false }] }
    if (url.includes("/clients/C1/inventory")) return { data: stockRows }
    if (url.includes("/clients/C1/items")) return { data: [{ id: "I1", sku: "WID-1", description: "Widget" }, { id: "I2", sku: "WID-2", description: "Gadget" }] }
    return { data: [] }
  })
}
beforeEach(() => { get.mockReset(); post.mockReset(); put.mockReset(); del.mockReset(); allowed = () => true; serve()
  put.mockResolvedValue({ data: {} }); del.mockResolvedValue({ data: {} }) })
afterEach(cleanup)
const plateCalls = () => get.mock.calls.filter(c => String(c[0]).includes("/plate-stock/P1")).length
const open = () => wrap(<PlateContents plateId="P1" onClose={() => {}} />)

describe("plate stock logic", () => {
  it("reads quantities", () => {
    expect(parseQty("4,5")).toBe(4.5); expect(parseQty(" 12 ")).toBe(12); expect(parseQty("")).toBeNull(); expect(parseQty("-1")).toBeNull(); expect(parseQty("1,2,3")).toBeNull(); expect(parseQty("abc")).toBeNull(); expect(parseQty("9".repeat(400))).toBeNull()
    expect(qtyProblem("x")).toMatch(/must be a number/); expect(qtyProblem("0")).toMatch(/more than zero/); expect(qtyProblem("0,0")).toMatch(/more than zero/)
    expect(qtyProblem("0.001")).toBeNull(); expect(qtyProblem("0.0001")).toMatch(/3 decimals/); expect(qtyProblem("999999999")).toBeNull(); expect(qtyProblem("1000000000")).toMatch(/too large/)
    expect(addProblem("", "5")).toMatch(/Choose the stock/); expect(addProblem("V1", "")).toMatch(/must be a number/); expect(addProblem("V1", "5")).toBeNull()
  })
  const items = [{ id: "I1", sku: "WID-1", description: "Widget" }, { id: "I2", sku: "WID-2", description: "Gadget" }]
  const locs = [{ id: "L1", code: "A-01", active: true }, { id: "L2", code: "A-02", active: true }, { id: "L3", code: "X-OFF", active: false }]
  it("offers only stock that can go on the plate", () => {
    const all = stockChoices(stockRows, items, locs, null)
    expect(all.map(c => c.id)).toEqual(["V1", "V3", "V2"]) // no zero stock (V4), no inactive location (V5); sorted by SKU then location
    expect(all[0].label).toBe("WID-1 · A-01"); expect(all[2].label).toBe("WID-2 · A-01 · quarantine"); expect(all[1].onHand).toBe(7)
    expect(stockChoices(stockRows, items, locs, "L1").map(c => c.id)).toEqual(["V1", "V2"]) // same location as the plate's stock
    expect(stockChoices(stockRows, [items[1]], locs, null).map(c => c.id)).toEqual(["V2"]) // unknown item left out
    expect(stockChoices([stockRows[2], stockRows[0]], items, locs, null).map(c => c.id)).toEqual(["V1", "V3"]) // same SKU: by location code
  })
})

describe("plate contents", () => {
  it("shows the lines, the warehouse and location, and says recording moves nothing", async () => {
    open()
    await screen.findByText("Stock on LP0000000001")
    expect(screen.getByText(/Warehouse JHB · location A-01/)).toBeTruthy()
    expect(screen.getByText(/changes no quantity/)).toBeTruthy()
    expect(screen.getByText("WID-1")).toBeTruthy(); expect(screen.getByText("Widget")).toBeTruthy()
    expect(screen.getByText("10")).toBeTruthy()
    expect(screen.queryByText("More than on hand")).toBeNull()
    expect(screen.queryByText("available")).toBeNull()
  })
  it("shows an empty plate and no location", async () => {
    serve(plateData({ lines: [], locationId: null, locationCode: null }))
    open()
    expect(await screen.findByText("Nothing is recorded on this plate.")).toBeTruthy()
    expect(screen.getByText(/Warehouse JHB\./)).toBeTruthy()
    expect(screen.queryByText(/location A-01/)).toBeNull()
  })
  it("flags stock that is now more than on hand, and non-available stock", async () => {
    serve(plateData({ lines: [line({ shortOnHand: true, onAllPlates: 12, status: "DAMAGED" })] }))
    open()
    expect(await screen.findByText("More than on hand")).toBeTruthy()
    expect(screen.getByText("damaged")).toBeTruthy()
    expect(screen.getByText("12")).toBeTruthy()
  })
  it("takes a line off and reloads", async () => {
    open()
    const btn = await screen.findByLabelText("Take WID-1 off the plate")
    const before = plateCalls()
    fireEvent.click(btn)
    await waitFor(() => expect(del).toHaveBeenCalledWith("/api/v1/warehousing/plate-stock/P1/lines/V1"))
    await waitFor(() => expect(plateCalls()).toBeGreaterThan(before))
  })
  it("shows the server's refusal when taking off", async () => {
    del.mockRejectedValue({ response: { data: { message: "Stock on this plate was not found." } } })
    open()
    fireEvent.click(await screen.findByLabelText("Take WID-1 off the plate"))
    expect(await screen.findByText(/was not found/)).toBeTruthy()
  })
  it("records stock: only the choosable stock, the posted body, then clears and reloads", async () => {
    open()
    await screen.findByText("Record stock on this plate")
    const save = screen.getByRole("button", { name: "Save on plate" }) as HTMLButtonElement
    expect(save.disabled).toBe(true); expect(save.title).toMatch(/Choose the stock/)
    expect((screen.getByLabelText("Stock") as HTMLSelectElement).disabled).toBe(true)
    expect(get).toHaveBeenCalledWith("/api/v1/warehousing/locations?warehouseId=W1")
    expect(get.mock.calls.some(c => String(c[0]).includes("/inventory") || String(c[0]).includes("/items"))).toBe(false)
    await screen.findByText("Acme")
    fireEvent.change(screen.getByLabelText("Client"), { target: { value: "C1" } })
    
    await screen.findByText(/WID-2 · A-01 · quarantine/)
    expect(screen.getByText(/WID-1 · A-01 \(10 on hand\)/)).toBeTruthy()
    const stockOptions = Array.from((screen.getByLabelText("Stock") as HTMLSelectElement).options).map(o => o.text).join("|")
    expect(stockOptions).not.toMatch(/A-02/) // the plate's stock is at A-01 only
    expect(stockOptions).not.toMatch(/X-OFF/)
    fireEvent.change(screen.getByLabelText("Stock"), { target: { value: "V2" } })
    expect(save.title).toMatch(/must be a number/)
    fireEvent.change(screen.getByLabelText("Quantity on the plate"), { target: { value: "2,5" } })
    expect(save.disabled).toBe(false)
    const before = plateCalls()
    fireEvent.click(save)
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/warehousing/plate-stock/P1/lines", { inventoryId: "V2", qty: 2.5 }))
    await waitFor(() => expect((screen.getByLabelText("Quantity on the plate") as HTMLInputElement).value).toBe(""))
    expect((screen.getByLabelText("Stock") as HTMLSelectElement).value).toBe("")
    await waitFor(() => expect(plateCalls()).toBeGreaterThan(before))
  })
  it("offers every location of the warehouse while the plate is empty, and a client change clears the stock", async () => {
    serve(plateData({ lines: [], locationId: null, locationCode: null }))
    open()
    await screen.findByText("Record stock on this plate")
    await screen.findByText("Acme")
    fireEvent.change(screen.getByLabelText("Client"), { target: { value: "C1" } })
    await screen.findByText(/A-02/)
    fireEvent.change(screen.getByLabelText("Stock"), { target: { value: "V3" } })
    expect((screen.getByLabelText("Stock") as HTMLSelectElement).value).toBe("V3")
    fireEvent.change(screen.getByLabelText("Client"), { target: { value: "" } })
    expect((screen.getByLabelText("Stock") as HTMLSelectElement).value).toBe("")
  })
  it("a different client clears the chosen stock, so the old stock is never sent", async () => {
    open()
    await screen.findByText("Acme")
    fireEvent.change(screen.getByLabelText("Client"), { target: { value: "C1" } })
    await screen.findByText(/WID-2/)
    fireEvent.change(screen.getByLabelText("Stock"), { target: { value: "V1" } })
    fireEvent.change(screen.getByLabelText("Quantity on the plate"), { target: { value: "2" } })
    const save = screen.getByRole("button", { name: "Save on plate" }) as HTMLButtonElement
    expect(save.disabled).toBe(false)
    fireEvent.change(screen.getByLabelText("Client"), { target: { value: "C2" } })
    expect(save.disabled).toBe(true); expect(save.title).toMatch(/Choose the stock/)
  })
  it("shows the server's refusal when saving", async () => {
    put.mockRejectedValue({ response: { data: { message: "Only 3 of this stock is on hand and not already on another plate." } } })
    open()
    await screen.findByText("Record stock on this plate")
    await screen.findByText("Acme")
    fireEvent.change(screen.getByLabelText("Client"), { target: { value: "C1" } })
    await screen.findByText(/WID-2/)
    fireEvent.change(screen.getByLabelText("Stock"), { target: { value: "V1" } })
    fireEvent.change(screen.getByLabelText("Quantity on the plate"), { target: { value: "9" } })
    fireEvent.click(screen.getByRole("button", { name: "Save on plate" }))
    expect(await screen.findByText(/not already on another plate/)).toBeTruthy()
  })
  it("is read-only without the right, and for a voided plate", async () => {
    allowed = p => p === "WAREHOUSING_READ"
    open()
    await screen.findByText("WID-1")
    expect(screen.queryByLabelText("Take WID-1 off the plate")).toBeNull()
    expect(screen.queryByText("Record stock on this plate")).toBeNull()
    cleanup()
    allowed = () => true
    serve(plateData({ plateStatus: "VOIDED" }))
    open()
    await screen.findByText("WID-1")
    expect(screen.queryByLabelText("Take WID-1 off the plate")).toBeNull()
    expect(screen.queryByText("Record stock on this plate")).toBeNull()
  })
  it("is offered to receivers and pickers", async () => {
    for (const right of ["WAREHOUSING_RECEIVE", "WAREHOUSING_PICK_PACK"]) {
      allowed = p => p === right
      open()
      expect(await screen.findByText("Record stock on this plate")).toBeTruthy()
      cleanup()
    }
  })
  it("shows an error when the plate cannot be loaded", async () => {
    get.mockRejectedValue({ response: { data: { message: "Licence plate not found" } } })
    open()
    expect(await screen.findByText(/not found/)).toBeTruthy()
  })
})

describe("moving a plate", () => {
  const locs = [{ id: "L1", code: "A-01", active: true }, { id: "L2", code: "B-02", active: true }, { id: "L3", code: "X-OFF", active: false }, { id: "L4", code: "A-03", active: true }]
  it("offers active locations except the current one, sorted by code", () => {
    expect(moveChoices(locs, "L1").map(l => l.id)).toEqual(["L4", "L2"])
    expect(moveChoices(locs, null).map(l => l.id)).toEqual(["L1", "L4", "L2"])
    expect(moveProblem("", 2)).toMatch(/Choose where/); expect(moveProblem("L2", 0)).toMatch(/no stock/); expect(moveProblem("L2", 1)).toBeNull()
  })
  it("posts the new location, clears the choice and refreshes the stock screens", async () => {
    post.mockResolvedValue({ data: {} })
    open()
    const btn = await screen.findByRole("button", { name: "Move plate and its stock" }) as HTMLButtonElement
    expect(btn.disabled).toBe(true); expect(btn.title).toMatch(/Choose where/)
    await screen.findByText("B-02", { selector: "option" }).catch(() => null)
    fireEvent.change(screen.getByLabelText("New location"), { target: { value: "L2" } })
    expect(btn.disabled).toBe(false)
    const before = plateCalls()
    fireEvent.click(btn)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/plate-stock/P1/move", { toLocationId: "L2" }))
    await waitFor(() => expect((screen.getByLabelText("New location") as HTMLSelectElement).value).toBe(""))
    await waitFor(() => expect(plateCalls()).toBeGreaterThan(before))
    expect(screen.getByText(/If any of it cannot move, nothing moves/)).toBeTruthy()
  })
  it("never lists the plate's own location, nor an inactive one", async () => {
    open()
    await screen.findByLabelText("New location")
    await waitFor(() => expect(screen.getAllByRole("option", { name: "A-02" }).length).toBeGreaterThan(0))
    const sel = screen.getByLabelText("New location") as HTMLSelectElement
    expect(Array.from(sel.options).map(o => o.text)).toEqual(["Choose…", "A-02"]) // A-01 is where it is; X-OFF is inactive
  })
  it("shows the server's refusal", async () => {
    post.mockRejectedValue({ response: { data: { message: "WID-1: the plate says 4 but only 1 is free to move. Nothing was moved; correct the plate first." } } })
    open()
    await screen.findByLabelText("New location")
    await waitFor(() => expect(screen.getAllByRole("option", { name: "A-02" }).length).toBeGreaterThan(0))
    fireEvent.change(screen.getByLabelText("New location"), { target: { value: "L2" } })
    fireEvent.click(screen.getByRole("button", { name: "Move plate and its stock" }))
    expect(await screen.findByText(/Nothing was moved/)).toBeTruthy()
  })
  it("needs the pick/pack, manage or admin right, an issued plate and some stock", async () => {
    allowed = p => p === "WAREHOUSING_RECEIVE"
    open()
    await screen.findByText("Record stock on this plate")
    expect(screen.queryByText("Move plate")).toBeNull()
    cleanup()
    allowed = p => p === "WAREHOUSING_PICK_PACK"
    open()
    expect(await screen.findByText("Move plate")).toBeTruthy()
    cleanup()
    allowed = () => true
    serve(plateData({ lines: [] })); open()
    await screen.findByText("Nothing is recorded on this plate.")
    expect(screen.queryByText("Move plate")).toBeNull()
    cleanup()
    serve(plateData({ plateStatus: "VOIDED" })); open()
    await screen.findByText("WID-1")
    expect(screen.queryByText("Move plate")).toBeNull()
  })
})

describe("wiring", () => {
  it("the Labels list opens the contents for issued plates only, and the right matches the server", () => {
    const tab = readFileSync("src/pages/warehousing/WhseLabelsTab.tsx", "utf8")
    expect(tab).toContain('{p.status === "ISSUED" && <button style={{ ...btnGhost, padding: "4px 10px", marginRight: 6 }} aria-label={`Stock on ${p.plateNumber}`} onClick={() => setViewing(p.id)}>Stock</button>}')
    expect(tab).toContain("{viewing && <PlateContents plateId={viewing} onClose={() => setViewing(null)} />}")
    const perms = readFileSync("src/pages/warehousing/whsePermissions.ts", "utf8")
    expect(perms).toContain('WHSE_PLATE_MOVE = ["WAREHOUSING_PICK_PACK", ...WHSE_WORK]')
    expect(perms).toContain('WHSE_PLATE_STOCK = ["WAREHOUSING_RECEIVE", "WAREHOUSING_PICK_PACK", ...WHSE_WORK]')
  })
})
