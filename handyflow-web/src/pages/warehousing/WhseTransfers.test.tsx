// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { readFileSync } from "node:fs"
import WhseTransfersTab, { type TransferDetail, type TransferSummary } from "./WhseTransfersTab"
import { arriveProblem, buildLines, headerProblem, onTheWay, type SendPosition } from "./transfers.logic"

const get = vi.fn(), post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a) } }))
let allowed: (p: string) => boolean = () => true
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true,
  usePermissions: (ps: string[], mode: "any" | "all" = "any") => (mode === "all" ? ps.every(allowed) : ps.some(allowed)) }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

const sum = (o: Partial<TransferSummary> = {}): TransferSummary => ({ id: "T1", number: "TRF00001", status: "DRAFT", clientId: "C1", clientName: "Acme", fromWarehouseId: "W1", fromWarehouse: "Joburg",
  toWarehouseId: "W2", toWarehouse: "Cape Town", lines: 1, createdAt: "2026-12-23T10:00:00Z", dispatchedAt: null, completedAt: null, ...o })
const det = (o: Partial<TransferSummary> = {}, lineOver = {}): TransferDetail => ({ summary: sum(o), notes: null, lines: [{ id: "L1", itemId: "I1", sku: "WID-1", itemDescription: "Widget", lotId: null, lotNumber: null,
  fromLocationId: "A1", fromLocationCode: "A-01", qtyPlanned: 10, qtySent: 10, qtyReceived: 4, qtyReturned: 0, qtyOnTheWay: 6, ...lineOver }] })

function serve(rows: TransferSummary[], detail: TransferDetail) {
  get.mockImplementation(async (url: string) => {
    if (url.includes("/transfer-orders/in-transit")) return { data: [] }
    if (url.includes("/transfer-orders/T1")) return { data: detail }
    if (url.includes("/transfer-orders")) return { data: rows }
    if (url.endsWith("/warehouses")) return { data: [{ id: "W1", code: "JHB", name: "Joburg", active: true }, { id: "W2", code: "CPT", name: "Cape Town", active: true }] }
    if (url.includes("/clients/C1/inventory")) return { data: [{ itemId: "I1", locationId: "A1", available: 8, status: "AVAILABLE", lotId: null }, { itemId: "I1", locationId: "A2", available: 5, status: "QUARANTINE", lotId: null }, { itemId: "I2", locationId: "A1", available: 3, status: "AVAILABLE", lotId: null },
      { itemId: "I3", locationId: "A1", available: 0, status: "AVAILABLE", lotId: null }, { itemId: "I1", locationId: "B1", available: 2, status: "AVAILABLE", lotId: "LT1" },
      { itemId: "I1", locationId: "A2", available: 4, status: "AVAILABLE", lotId: "LT2" }] }
    if (url.includes("/clients/C1/items")) return { data: [{ id: "I1", sku: "WID-1", description: "Widget" }, { id: "I2", sku: "SER-2", description: "Serial", serialTracked: true }, { id: "I3", sku: "ZERO-3", description: "None left" }] }
    if (url.endsWith("/clients")) return { data: [{ id: "C1", tradingName: "Acme" }] }
    if (url.includes("/lots")) return { data: [{ id: "LT1", lotNumber: "BLK-1", blocked: true }, { id: "LT2", lotNumber: "OK-2", blocked: false }] }
    if (url.includes("/locations")) return { data: [{ id: "A1", code: "A-01", active: true }, { id: "A2", code: "A-02", active: true }, { id: "B1", code: "B-01", active: true }, { id: "X1", code: "X-OFF", active: false }] }
    return { data: [] }
  })
}
beforeEach(() => { get.mockReset(); post.mockReset(); post.mockResolvedValue({ data: {} }); allowed = () => true })
afterEach(cleanup)

const pos = (o: Partial<SendPosition> = {}): SendPosition => ({ key: "k1", itemId: "I1", sku: "WID-1", description: "", lotId: null, lotNumber: null, locationId: "A1", locationCode: "A-01", available: 8, ...o })

describe("transfer logic", () => {
  it("builds lines from typed quantities", () => {
    expect(buildLines([pos()], { k1: "5" }).lines).toEqual([{ itemId: "I1", lotId: null, fromLocationId: "A1", qty: 5 }])
    expect(buildLines([pos()], { k1: "8" }).problem).toBeNull()
    expect(buildLines([pos()], { k1: "8.001" }).problem).toMatch(/only 8 is available/)
    expect(buildLines([pos()], { k1: "abc" }).problem).toMatch(/as a number/)
    expect(buildLines([pos()], { k1: "1.0005" }).problem).toMatch(/three decimals/)
    expect(buildLines([pos()], { k1: "" }).problem).toMatch(/at least one/)
    expect(buildLines([pos()], { k1: "0" }).problem).toMatch(/at least one/)
    expect(buildLines([pos(), pos({ key: "k2", locationId: "A2" })], { k1: "2", k2: "0" }).lines.length).toBe(1)
  })
  it("checks the header", () => {
    expect(headerProblem("", "a", "b")).toMatch(/client/)
    expect(headerProblem("c", "", "b")).toMatch(/Choose the warehouse/)
    expect(headerProblem("c", "a", "a")).toMatch(/different/)
    expect(headerProblem("c", "a", "b")).toBeNull()
  })
  it("works out what is on its way and checks a receipt", () => {
    expect(onTheWay({ qtySent: 10, qtyReceived: 4, qtyReturned: 1 })).toBe(5)
    expect(arriveProblem("0", "L", 5)).toMatch(/above zero/)
    expect(arriveProblem("5,1", "L", 5)).toMatch(/Only 5/)
    expect(arriveProblem("5", "", 5)).toMatch(/location/)
    expect(arriveProblem("5", "L", 5)).toBeNull()
  })
})

describe("transfers tab", () => {
  it("lists transfers and lets a draft be dispatched", async () => {
    serve([sum()], det())
    wrap(<WhseTransfersTab />)
    await waitFor(() => expect(screen.getByText("TRF00001")).toBeTruthy())
    fireEvent.click(screen.getByText("Open"))
    await waitFor(() => expect(screen.getByText(/Dispatch: stock leaves now/)).toBeTruthy())
    fireEvent.click(screen.getByText(/Dispatch: stock leaves now/))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/transfer-orders/T1/dispatch"))
  })
  it("cancels a draft", async () => {
    serve([sum()], det())
    wrap(<WhseTransfersTab />)
    await waitFor(() => screen.getByText("Open")); fireEvent.click(screen.getByText("Open"))
    await waitFor(() => screen.getByText("Cancel draft")); fireEvent.click(screen.getByText("Cancel draft"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/transfer-orders/T1/cancel"))
  })
  it("creates a draft from good, non-serial stock only", async () => {
    serve([], det())
    wrap(<WhseTransfersTab />)
    fireEvent.click(await screen.findByText("New transfer"))
    await screen.findByText("Acme"); await screen.findByText("JHB · Joburg", { selector: "#tr-from option" })
    fireEvent.change(screen.getByLabelText("Client"), { target: { value: "C1" } })
    fireEvent.change(screen.getByLabelText("From warehouse"), { target: { value: "W1" } })
    fireEvent.change(screen.getByLabelText("To warehouse"), { target: { value: "W2" } })
    const box = await screen.findByLabelText("Send WID-1 from A-01")
    expect(screen.queryByLabelText(/Send SER-2/)).toBeNull()
    expect(screen.queryByLabelText("Send WID-1 from A-02")).toBeTruthy() // only the unblocked lot LT2 is there
    expect(screen.getByText("OK-2")).toBeTruthy()
    expect(screen.queryByText("BLK-1")).toBeNull()
    expect(screen.queryByLabelText(/Send ZERO-3/)).toBeNull()
    expect((screen.getByText("Save draft") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(box, { target: { value: "5" } })
    fireEvent.click(screen.getByText("Save draft"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/transfer-orders",
      { clientId: "C1", fromWarehouseId: "W1", toWarehouseId: "W2", notes: null, lines: [{ itemId: "I1", lotId: null, fromLocationId: "A1", qty: 5 }] }))
  })
  it("receives in part at the destination and sends the rest back to the source", async () => {
    serve([sum({ status: "IN_TRANSIT" })], det({ status: "IN_TRANSIT" }))
    wrap(<WhseTransfersTab />)
    await waitFor(() => screen.getByText("Open")); fireEvent.click(screen.getByText("Open"))
    const qty = await screen.findByLabelText("Receive quantity for WID-1")
    await screen.findAllByText("B-01")
    expect(screen.queryByText("X-OFF")).toBeNull()
    fireEvent.change(qty, { target: { value: "4" } })
    fireEvent.change(screen.getByLabelText("Receive location for WID-1"), { target: { value: "B1" } })
    fireEvent.click(screen.getByText("Receive"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/transfer-orders/T1/lines/L1/receive", { qty: 4, locationId: "B1" }))
    fireEvent.change(screen.getByLabelText("Send back location for WID-1"), { target: { value: "A1" } })
    fireEvent.click(screen.getByText("Send back"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/transfer-orders/T1/lines/L1/send-back", { qty: 6, locationId: "A1" }))
  })
  it("cannot receive more than is on its way", async () => {
    serve([sum({ status: "IN_TRANSIT" })], det({ status: "IN_TRANSIT" }))
    wrap(<WhseTransfersTab />)
    await waitFor(() => screen.getByText("Open")); fireEvent.click(screen.getByText("Open"))
    fireEvent.change(await screen.findByLabelText("Receive quantity for WID-1"), { target: { value: "7" } })
    fireEvent.change(screen.getByLabelText("Receive location for WID-1"), { target: { value: "B1" } })
    expect((screen.getByText("Receive") as HTMLButtonElement).disabled).toBe(true)
  })
  it("hides the actions from people without the rights", async () => {
    allowed = p => p === "WAREHOUSING_READ"
    serve([sum()], det())
    wrap(<WhseTransfersTab />)
    await waitFor(() => screen.getByText("Open"))
    expect(screen.queryByText("New transfer")).toBeNull()
    fireEvent.click(screen.getByText("Open"))
    await screen.findByText(/Transfer TRF00001/)
    expect(screen.queryByText(/Dispatch: stock leaves now/)).toBeNull()
    expect(screen.queryByText("Cancel draft")).toBeNull()
  })
  it("hides receiving from people who may only dispatch", async () => {
    allowed = p => p === "WAREHOUSING_DISPATCH"
    serve([sum({ status: "IN_TRANSIT" })], det({ status: "IN_TRANSIT" }))
    wrap(<WhseTransfersTab />)
    await waitFor(() => screen.getByText("Open")); fireEvent.click(screen.getByText("Open"))
    await screen.findByText(/Transfer TRF00001/)
    expect(screen.queryByLabelText("Receive quantity for WID-1")).toBeNull()
  })
})

describe("wiring", () => {
  const src = (p: string) => readFileSync(`src/${p}`, "utf8")
  it("is on the warehousing page and menu, and uses the right lists", () => {
    expect(src("pages/warehousing/WarehousingPage.tsx")).toMatch(/case "transfers":\s+return <WhseTransfersTab \/>/)
    expect(src("navigation/moduleSections.ts")).toMatch(/id: 'transfers', label: 'Transfers'/)
    const perms = src("pages/warehousing/whsePermissions.ts")
    expect(perms).toContain('WHSE_TRANSFER_SEND = ["WAREHOUSING_DISPATCH", ...WHSE_WORK]')
    expect(perms).toContain('WHSE_TRANSFER_ARRIVE = ["WAREHOUSING_RECEIVE", ...WHSE_WORK]')
    const tab = src("pages/warehousing/WhseTransfersTab.tsx")
    expect(tab).toContain("warehouseId={s.toWarehouseId} mode=\"receive\"")
    expect(tab).toContain('qc.invalidateQueries({ queryKey: ["whse-client-inventory"] })')
    expect(tab).toContain("warehouseId={s.fromWarehouseId} mode=\"send-back\"")
    expect(tab).toContain('s.status === "DRAFT" && canSend')
    expect(tab).toContain('s.status === "IN_TRANSIT" && canArrive')
  })
})
