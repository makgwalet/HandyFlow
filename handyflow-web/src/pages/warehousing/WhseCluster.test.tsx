// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { readFileSync } from "node:fs"
import WhseWavesTab, { type WaveDetail } from "./WhseWavesTab"
import { statusMark, toteCsv, toteFileName, toteLabel, type Cluster } from "./cluster.logic"

const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: vi.fn(), delete: vi.fn() } }))
let allowed: (p: string) => boolean = () => true
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true,
  usePermissions: (ps: string[], mode: "any" | "all" = "any") => (mode === "all" ? ps.every(allowed) : ps.some(allowed)) }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

const summary = (status: string) => ({ id: "W1", number: "WVE00001", clientId: "C1", clientName: "Acme", status, allowPartial: false, notes: null, orders: 2, tasksOpen: 1, tasksDone: 1, tasksShort: 0,
  createdAt: "2026-12-23T10:00:00Z", releasedAt: status === "RELEASED" ? "2026-12-23T11:00:00Z" : null })
const detail = (status = "RELEASED"): WaveDetail => ({ summary: summary(status) as WaveDetail["summary"],
  orders: [{ orderId: "O1", orderReference: "SO-10", status: "PICKING", shipToName: null, lines: 1, unitsOrdered: 8 }, { orderId: "O2", orderReference: "SO-20", status: "PICKING", shipToName: null, lines: 1, unitsOrdered: 0 }],
  demand: [], pickList: [{ itemId: "I1", sku: "WID-1", description: "Widget", lotId: null, lotNumber: null, locationId: "L1", locationCode: "A-01", qty: 8, qtyDone: 3,
    orders: [{ taskId: "T1", orderId: "O1", orderReference: "SO-10", qty: 8, qtyDone: 3, status: "OPEN" }] }] })
const cluster = (): Cluster => ({ summary: { number: "WVE00001", clientName: "Acme" },
  totes: [{ number: 1, orderId: "O1", orderReference: "SO-10" }, { number: 2, orderId: "O2", orderReference: "SO-20" }],
  toteTotals: [{ tote: 1, orderId: "O1", orderReference: "SO-10", stops: 2, units: 10, unitsDone: 3 }, { tote: 2, orderId: "O2", orderReference: "SO-20", stops: 0, units: 0, unitsDone: 0 }],
  stops: [
    { stop: 1, line: { sku: "WID-1", description: "Widget", lotNumber: null, locationCode: "A-01", qty: 8, qtyDone: 3 }, totes: [
      { tote: 1, orderId: "O1", orderReference: "SO-10", taskId: "T1", qty: 5, qtyDone: 3, status: "DONE" }, { tote: 3, orderId: "O3", orderReference: null, taskId: "T9", qty: 3, qtyDone: 0, status: "SHORT" }] },
    { stop: 2, line: { sku: "=GAD", description: null, lotNumber: "LOT-9", locationCode: "B-01", qty: 2, qtyDone: 0 }, totes: [{ tote: 1, orderId: "O1", orderReference: "SO-10", taskId: "T3", qty: 2, qtyDone: 0, status: "OPEN" }] }] })

function serve(d = detail(), c: Cluster | Error = cluster()) {
  get.mockImplementation(async (url: string) => {
    if (url.endsWith("/cluster")) { if (c instanceof Error) throw { response: { data: { message: c.message } } }; return { data: c } }
    if (url.includes("/pick-waves/W1")) return { data: d }
    if (url.includes("/pick-waves")) return { data: [d.summary] }
    return { data: [] }
  })
}
beforeEach(() => { get.mockReset(); allowed = () => true; serve() })
afterEach(cleanup)
const open = async () => { wrap(<WhseWavesTab />); await screen.findByText("WVE00001"); fireEvent.click(screen.getByText("Open")); await screen.findByText("WVE00001 · Acme") }

describe("cluster logic", () => {
  it("words totes and marks", () => {
    expect(toteLabel(3, "SO-10")).toBe("Tote 3 · SO-10"); expect(toteLabel(3, null)).toBe("Tote 3"); expect(toteLabel(1, "")).toBe("Tote 1")
    expect(statusMark("SHORT")).toBe(" (short)"); expect(statusMark("DONE")).toBe(" ✓"); expect(statusMark("OPEN")).toBe("")
    expect(toteFileName("WVE00001", "2026-12-23")).toBe("totes-wve00001-2026-12-23.csv"); expect(toteFileName("WVE 2/1", "2026-12-23")).toBe("totes-wve-2-1-2026-12-23.csv")
  })
  it("builds the file: one row per stop per tote, then the tote totals, with formula cells defused", () => {
    const rows = toteCsv(cluster()).split("\n")
    expect(rows[0]).toBe("Wave,WVE00001,Acme"); expect(rows[1]).toBe("")
    expect(rows[2]).toBe("Stop,Location,SKU,Description,Lot,Tote,Order,Quantity,Picked,Status")
    expect(rows[3]).toBe("1,A-01,WID-1,Widget,,1,SO-10,5,3,DONE")
    expect(rows[4]).toBe("1,A-01,WID-1,Widget,,3,,3,0,SHORT")
    expect(rows[5]).toBe("2,B-01,'=GAD,,LOT-9,1,SO-10,2,0,OPEN")
    expect(rows[6]).toBe("")
    expect(rows[7]).toBe("Tote,Order,Stops,Units,Units picked")
    expect(rows[8]).toBe("1,SO-10,2,10,3"); expect(rows[9]).toBe("2,SO-20,0,0,0")
    expect(rows[10]).toBe("")
    expect(rows.length).toBe(11)
  })
})

describe("cluster view on a released wave", () => {
  it("does not load the tote list until By tote is chosen, and goes back", async () => {
    await open()
    expect(screen.getByText("Combined pick list, in walking order")).toBeTruthy()
    expect(screen.getByRole("tab", { name: "By location" }).getAttribute("aria-selected")).toBe("true")
    expect(get.mock.calls.some(c => String(c[0]).endsWith("/cluster"))).toBe(false)
    fireEvent.click(screen.getByRole("tab", { name: "By tote" }))
    await screen.findByText("Tote 1 · SO-10")
    expect(get).toHaveBeenCalledWith("/api/v1/warehousing/pick-waves/W1/cluster")
    expect(screen.getByRole("tab", { name: "By tote" }).getAttribute("aria-selected")).toBe("true")
    expect(screen.getByRole("tab", { name: "By location" }).getAttribute("aria-selected")).toBe("false")
    expect(screen.getByText("Pick by tote, in walking order")).toBeTruthy()
    expect(screen.queryByText("Combined pick list, in walking order")).toBeNull()
    expect(screen.queryByText("This list is a guide. Record each pick on its own order.")).toBeNull()
    fireEvent.click(screen.getByRole("tab", { name: "By location" }))
    expect(screen.getByText("Combined pick list, in walking order")).toBeTruthy()
    expect(screen.getByText("This list is a guide. Record each pick on its own order.")).toBeTruthy()
  })
  it("shows the totes and the quantity for each tote at each stop", async () => {
    await open()
    fireEvent.click(screen.getByRole("tab", { name: "By tote" }))
    await screen.findByText("Tote 2 · SO-20")
    expect(screen.getByText("2 stops · 3 of 10 units picked")).toBeTruthy()
    expect(screen.getByText("nothing to pick")).toBeTruthy()
    expect(screen.getByText("Tote 1: 5 ✓")).toBeTruthy()
    expect(screen.getByText("Tote 3: 3 (short)")).toBeTruthy()
    expect(screen.getByText("Tote 1: 2")).toBeTruthy()
    expect(screen.getByText("A-01")).toBeTruthy(); expect(screen.getByText("B-01")).toBeTruthy(); expect(screen.getByText("LOT-9")).toBeTruthy()
    expect(screen.getByText(/Totes are numbered by order reference/)).toBeTruthy()
    expect(screen.getByText("–")).toBeTruthy() // the first stop has no lot
    expect((screen.getByText("A-01").closest("tr") as HTMLTableRowElement).cells[0].textContent).toBe("1")
    expect((screen.getByText("B-01").closest("tr") as HTMLTableRowElement).cells[0].textContent).toBe("2")
  })
  it("says so when there is nothing to pick, and one stop is worded in the singular", async () => {
    const c = cluster(); c.stops = []; c.toteTotals = [{ ...c.toteTotals[0], stops: 1 }]
    serve(detail(), c)
    await open()
    fireEvent.click(screen.getByRole("tab", { name: "By tote" }))
    expect(await screen.findByText("There is nothing to pick.")).toBeTruthy()
    expect(screen.getByText("1 stop · 3 of 10 units picked")).toBeTruthy()
  })
  it("downloads the file with the right name and text", async () => {
    let blob: Blob | undefined; let name = ""
    const createObjectURL = vi.fn((b: Blob) => { blob = b; return "blob:x" }), revokeObjectURL = vi.fn()
    Object.assign(window.URL, { createObjectURL, revokeObjectURL })
    const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (this: HTMLAnchorElement) { name = this.download })
    await open()
    fireEvent.click(screen.getByRole("tab", { name: "By tote" }))
    fireEvent.click(await screen.findByText("Download CSV"))
    expect(click).toHaveBeenCalledTimes(1)
    expect(name).toMatch(/^totes-wve00001-\d{4}-\d{2}-\d{2}\.csv$/)
    expect(blob!.type).toBe("text/csv")
    const text = await new Promise<string>(res => { const r = new FileReader(); r.onload = () => res(String(r.result)); r.readAsText(blob!) })
    expect(text).toBe(toteCsv(cluster()))
    expect(revokeObjectURL).toHaveBeenCalledWith("blob:x")
    click.mockRestore()
  })
  it("shows the server's refusal", async () => {
    serve(detail(), new Error("Only a released wave has a cluster pick list; this one is draft."))
    await open()
    fireEvent.click(screen.getByRole("tab", { name: "By tote" }))
    expect(await screen.findByText(/cluster pick list/)).toBeTruthy()
  })
  it("a draft wave has no pick list views", async () => {
    serve(detail("DRAFT"))
    await open()
    expect(screen.queryByRole("tab", { name: "By tote" })).toBeNull()
  })
})

describe("wiring", () => {
  it("the wave screen uses the cluster list", () => {
    const tab = readFileSync("src/pages/warehousing/WhseWavesTab.tsx", "utf8")
    expect(tab).toContain('{view === "tote" ? <WaveCluster waveId={id} /> : data.pickList.length === 0')
    expect(tab).toContain('{view === "location" && <p style=')
    const c = readFileSync("src/pages/warehousing/WaveCluster.tsx", "utf8")
    expect(c).toContain("/api/v1/warehousing/pick-waves/${waveId}/cluster")
  })
})
