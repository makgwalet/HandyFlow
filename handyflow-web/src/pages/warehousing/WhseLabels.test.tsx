// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { readFileSync } from "node:fs"
import WhseLabelsTab from "./WhseLabelsTab"
import { copiesProblem, idsProblem, issueProblem, sizeBody, zplFileName } from "./labels.logic"

const get = vi.fn(), post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a) } }))
let allowed: (p: string) => boolean = () => true
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true,
  usePermissions: (ps: string[], mode: "any" | "all" = "any") => (mode === "all" ? ps.every(allowed) : ps.some(allowed)) }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

const plate = (o: Record<string, unknown> = {}) => ({ id: "P1", plateNumber: "LP0000000001", warehouseId: "W1", warehouseCode: "JHB", status: "ISSUED", voidReason: null, issuedAt: "2026-12-23T10:00:00Z", voidedAt: null, ...o })
function serve(plates = [plate(), plate({ id: "P2", plateNumber: "LP0000000002", status: "VOIDED", voidReason: "Printed twice" })]) {
  get.mockImplementation(async (url: string) => {
    if (url.endsWith("/warehouses")) return { data: [{ id: "W1", code: "JHB", name: "Joburg", active: true }, { id: "W2", code: "OLD", name: "Closed", active: false }] }
    if (url.includes("/locations")) return { data: [{ id: "L1", code: "A-01", zone: "Zone A", description: "Pick face", active: true }, { id: "L2", code: "A-02", active: true }, { id: "L3", code: "X-OFF", active: false }] }
    if (url.endsWith("/clients")) return { data: [{ id: "C1", tradingName: "Acme" }, { id: "C2", tradingName: "Beta" }] }
    if (url.includes("/clients/C2/items")) return { data: [{ id: "I9", sku: "BET-9", description: "Other" }] }
    if (url.includes("/clients/C1/items")) return { data: [{ id: "I1", sku: "WID-1", description: "Widget" }, { id: "I2", sku: "WID-2", description: "Gadget" }] }
    if (url.includes("/labels/plates")) return { data: plates }
    return { data: [] }
  })
}
beforeEach(() => { get.mockReset(); post.mockReset(); allowed = () => true; serve()
  post.mockResolvedValue({ data: { labels: 2, zpl: "^XA^XZ\n^XA^XZ\n" } }) })
afterEach(cleanup)

describe("label logic", () => {
  it("checks sizes", () => {
    expect(sizeBody("", "", "")).toEqual({ body: undefined, problem: null })
    expect(sizeBody("60", "40", "12")).toEqual({ body: { widthMm: 60, heightMm: 40, dotsPerMm: 12 }, problem: null })
    expect(sizeBody("25", "20", "6").problem).toBeNull()
    expect(sizeBody("210", "300", "8").problem).toBeNull()
    expect(sizeBody("24", "", "").problem).toMatch(/Width/)
    expect(sizeBody("211", "", "").problem).toMatch(/Width/)
    expect(sizeBody("abc", "", "").problem).toMatch(/Width/)
    expect(sizeBody("", "19", "").problem).toMatch(/Height/)
    expect(sizeBody("", "301", "").problem).toMatch(/Height/)
    expect(sizeBody("", "x", "").problem).toMatch(/Height/)
    expect(sizeBody("", "", "7").problem).toMatch(/Dots/)
    expect(sizeBody("", "", "6.5").problem).toMatch(/Dots/)
    expect(sizeBody("", "50", "").body).toEqual({ heightMm: 50 })
  })
  it("checks counts, copies and file names", () => {
    expect(idsProblem(0)).toMatch(/at least one/); expect(idsProblem(1)).toBeNull(); expect(idsProblem(200)).toBeNull(); expect(idsProblem(201)).toMatch(/at most 200/)
    expect(copiesProblem("1")).toBeNull(); expect(copiesProblem("20")).toBeNull(); expect(copiesProblem("21")).toMatch(/1 to 20/); expect(copiesProblem("0")).toMatch(/1 to 20/)
    expect(copiesProblem("")).toMatch(/1 to 20/); expect(copiesProblem("1.5")).toMatch(/1 to 20/)
    expect(issueProblem("", "5")).toMatch(/warehouse/); expect(issueProblem("W1", "0")).toMatch(/1 to 200/); expect(issueProblem("W1", "201")).toMatch(/1 to 200/)
    expect(issueProblem("W1", "200")).toBeNull(); expect(issueProblem("W1", "abc")).toMatch(/1 to 200/)
    expect(zplFileName("Pallet plates", "2026-12-23")).toBe("labels-pallet-plates-2026-12-23.zpl")
    expect(zplFileName("Plates 2", "2026-12-23")).toBe("labels-plates-2-2026-12-23.zpl")
  })
})

describe("location labels", () => {
  it("lists active locations, makes labels for the chosen ones and shows the text", async () => {
    wrap(<WhseLabelsTab />)
    await screen.findByText("JHB · Joburg")
    expect(screen.queryByText("OLD · Closed")).toBeNull()
    expect(screen.queryByRole("button", { name: "Make labels" })).toBeNull()
    fireEvent.change(document.getElementById("ll-wh")!, { target: { value: "W1" } })
    await screen.findByText("A-01")
    expect(screen.queryByText("X-OFF")).toBeNull()
    expect(screen.getByText("Zone A · Pick face")).toBeTruthy()
    const make = screen.getByRole("button", { name: "Make labels" }) as HTMLButtonElement
    expect(make.disabled).toBe(true); expect(make.title).toMatch(/at least one/)
    fireEvent.click(screen.getByLabelText(/A-01/))
    expect(make.disabled).toBe(false)
    fireEvent.click(make)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/labels/locations", { ids: ["L1"], size: undefined }))
    expect(await screen.findByText("2 labels ready")).toBeTruthy()
    expect((screen.getByLabelText("Label text") as HTMLTextAreaElement).value).toBe("^XA^XZ\n^XA^XZ\n")
    expect(screen.getByText(/Nothing is printed from here/)).toBeTruthy()
  })
  it("chooses all, clears, and sends a custom size", async () => {
    wrap(<WhseLabelsTab />)
    await screen.findByText("JHB · Joburg")
    fireEvent.change(document.getElementById("ll-wh")!, { target: { value: "W1" } })
    await screen.findByText("A-01")
    fireEvent.click(screen.getByText("Choose all"))
    expect((screen.getByLabelText(/A-02/) as HTMLInputElement).checked).toBe(true)
    fireEvent.click(screen.getByText("Clear"))
    expect((screen.getByLabelText(/A-02/) as HTMLInputElement).checked).toBe(false)
    fireEvent.click(screen.getByText("Choose all"))
    fireEvent.change(screen.getByLabelText("Width (mm)"), { target: { value: "10" } })
    const make = screen.getByRole("button", { name: "Make labels" }) as HTMLButtonElement
    expect(make.disabled).toBe(true); expect(make.title).toMatch(/Width/)
    fireEvent.change(screen.getByLabelText("Width (mm)"), { target: { value: "60" } })
    fireEvent.change(screen.getByLabelText("Dots per mm"), { target: { value: "12" } })
    fireEvent.click(make)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/labels/locations", { ids: ["L1", "L2"], size: { widthMm: 60, dotsPerMm: 12 } }))
  })
  it("starts clean when the warehouse changes", async () => {
    wrap(<WhseLabelsTab />)
    await screen.findByText("JHB · Joburg")
    fireEvent.change(document.getElementById("ll-wh")!, { target: { value: "W1" } })
    await screen.findByText("A-01")
    fireEvent.click(screen.getByLabelText(/A-01/)); fireEvent.click(screen.getByRole("button", { name: "Make labels" }))
    await screen.findByText("2 labels ready")
    fireEvent.change(document.getElementById("ll-wh")!, { target: { value: "" } })
    expect(screen.queryByText("2 labels ready")).toBeNull()
  })
  it("shows the server's refusal", async () => {
    post.mockRejectedValue({ response: { data: { message: "Location was not found." } } })
    wrap(<WhseLabelsTab />)
    await screen.findByText("JHB · Joburg")
    fireEvent.change(document.getElementById("ll-wh")!, { target: { value: "W1" } })
    await screen.findByText("A-01")
    fireEvent.click(screen.getByLabelText(/A-01/)); fireEvent.click(screen.getByRole("button", { name: "Make labels" }))
    expect(await screen.findByText(/Location was not found/)).toBeTruthy()
  })
})

describe("item labels", () => {
  it("sends the chosen items with copies", async () => {
    wrap(<WhseLabelsTab />)
    fireEvent.click(screen.getByRole("tab", { name: "Items" }))
    await screen.findByText("Acme")
    fireEvent.change(document.getElementById("il-client")!, { target: { value: "C1" } })
    await screen.findByText("WID-1")
    const make = screen.getByRole("button", { name: "Make labels" }) as HTMLButtonElement
    expect(make.disabled).toBe(true)
    fireEvent.click(screen.getByLabelText(/WID-2/))
    fireEvent.change(screen.getByLabelText("Copies of each"), { target: { value: "0" } })
    expect(make.disabled).toBe(true); expect(make.title).toMatch(/1 to 20/)
    fireEvent.change(screen.getByLabelText("Copies of each"), { target: { value: "3" } })
    expect(make.disabled).toBe(false)
    fireEvent.click(make)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/labels/items", { ids: ["I2"], copies: 3, size: undefined }))
  })
  it("starts clean when the client changes", async () => {
    wrap(<WhseLabelsTab />)
    fireEvent.click(screen.getByRole("tab", { name: "Items" }))
    await screen.findByText("Acme")
    fireEvent.change(document.getElementById("il-client")!, { target: { value: "C1" } })
    await screen.findByText("WID-1")
    fireEvent.click(screen.getByLabelText(/WID-1/))
    fireEvent.change(document.getElementById("il-client")!, { target: { value: "C2" } })
    await screen.findByText("BET-9")
    fireEvent.change(document.getElementById("il-client")!, { target: { value: "C1" } })
    await screen.findByText("WID-1")
    expect((screen.getByLabelText(/WID-1/) as HTMLInputElement).checked).toBe(false)
    expect((screen.getByRole("button", { name: "Make labels" }) as HTMLButtonElement).disabled).toBe(true)
  })
  it("unchooses an item on a second click", async () => {
    wrap(<WhseLabelsTab />)
    fireEvent.click(screen.getByRole("tab", { name: "Items" }))
    await screen.findByText("Acme")
    fireEvent.change(document.getElementById("il-client")!, { target: { value: "C1" } })
    await screen.findByText("WID-1")
    fireEvent.click(screen.getByLabelText(/WID-1/)); fireEvent.click(screen.getByLabelText(/WID-1/))
    expect((screen.getByRole("button", { name: "Make labels" }) as HTMLButtonElement).disabled).toBe(true)
  })
})

describe("pallet plates", () => {
  const open = async () => { wrap(<WhseLabelsTab />); fireEvent.click(screen.getByRole("tab", { name: "Pallet plates" })); await screen.findByText("LP0000000001") }
  it("lists plates; a voided plate has no checkbox or void button", async () => {
    await open()
    expect(screen.getByText("LP0000000002")).toBeTruthy()
    expect(screen.getByText("Printed twice")).toBeTruthy()
    expect(screen.getByLabelText("Choose LP0000000001")).toBeTruthy()
    expect(screen.queryByLabelText("Choose LP0000000002")).toBeNull()
    expect(screen.getAllByText("Void").length).toBe(1)
  })
  it("opens the stock on an issued plate, and a voided plate has no Stock button", async () => {
    const base = get.getMockImplementation()!
    get.mockImplementation(async (url: string) => url.includes("/plate-stock/P1")
      ? { data: { plateId: "P1", plateNumber: "LP0000000001", plateStatus: "ISSUED", warehouseId: "W1", warehouseCode: "JHB", locationId: null, locationCode: null, lines: [] } }
      : base(url))
    await open()
    expect(screen.queryByLabelText("Stock on LP0000000002")).toBeNull()
    expect(screen.getAllByText("Stock").length).toBe(1)
    fireEvent.click(screen.getByLabelText("Stock on LP0000000001"))
    expect(await screen.findByText("Nothing is recorded on this plate.")).toBeTruthy()
    expect(get).toHaveBeenCalledWith("/api/v1/warehousing/plate-stock/P1")
    fireEvent.click(screen.getAllByRole("button", { name: "Close" })[0])
    await waitFor(() => expect(screen.queryByText("Nothing is recorded on this plate.")).toBeNull())
  })
  it("issues plates for a warehouse and shows the text", async () => {
    post.mockResolvedValue({ data: { plates: [plate(), plate({ id: "P3" })], zpl: "^XA^XZ\n" } })
    await open()
    const issue = screen.getByRole("button", { name: "Issue new plates" }) as HTMLButtonElement
    expect(issue.disabled).toBe(true); expect(issue.title).toMatch(/warehouse/)
    expect(screen.queryByText("OLD · Closed")).toBeNull()
    fireEvent.change(document.getElementById("pl-wh")!, { target: { value: "W1" } })
    fireEvent.change(document.getElementById("pl-count")!, { target: { value: "0" } })
    expect(issue.disabled).toBe(true)
    fireEvent.change(document.getElementById("pl-count")!, { target: { value: "2" } })
    fireEvent.click(issue)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/labels/plates/issue", { warehouseId: "W1", count: 2, size: undefined }))
    expect(await screen.findByText("2 labels ready")).toBeTruthy()
    await waitFor(() => expect(get.mock.calls.filter(c => String(c[0]).includes("/labels/plates")).length).toBeGreaterThan(1))
  })
  it("prints chosen plates again", async () => {
    await open()
    const again = screen.getByRole("button", { name: "Print chosen again" }) as HTMLButtonElement
    expect(again.disabled).toBe(true)
    fireEvent.click(screen.getByLabelText("Choose LP0000000001"))
    fireEvent.click(again)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/labels/plates/reprint", { ids: ["P1"], size: undefined }))
  })
  it("voids with a reason of at least 5 characters", async () => {
    await open()
    fireEvent.click(screen.getByText("Void"))
    const go = screen.getByRole("button", { name: "Void plate" }) as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason *"), { target: { value: "  Printed twice by mistake " } })
    fireEvent.click(go)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/labels/plates/P1/void", { reason: "Printed twice by mistake" }))
    await waitFor(() => expect(screen.queryByRole("button", { name: "Void plate" })).toBeNull())
  })
  it("reloads the list after a void and drops the voided plate from the chosen ones", async () => {
    await open()
    fireEvent.click(screen.getByLabelText("Choose LP0000000001"))
    expect((screen.getByRole("button", { name: "Print chosen again" }) as HTMLButtonElement).disabled).toBe(false)
    const before = get.mock.calls.filter(c => String(c[0]).includes("/labels/plates")).length
    fireEvent.click(screen.getByText("Void"))
    fireEvent.change(screen.getByLabelText("Reason *"), { target: { value: "Printed twice" } })
    fireEvent.click(screen.getByRole("button", { name: "Void plate" }))
    await waitFor(() => expect(get.mock.calls.filter(c => String(c[0]).includes("/labels/plates")).length).toBeGreaterThan(before))
    await waitFor(() => expect((screen.getByRole("button", { name: "Print chosen again" }) as HTMLButtonElement).disabled).toBe(true))
  })
  it("says '1 label' for one", async () => {
    post.mockResolvedValue({ data: { labels: 1, zpl: "^XA^XZ\n" } })
    await open()
    fireEvent.click(screen.getByLabelText("Choose LP0000000001")); fireEvent.click(screen.getByRole("button", { name: "Print chosen again" }))
    expect(await screen.findByText("1 label ready")).toBeTruthy()
    expect((screen.getByLabelText("Label text") as HTMLTextAreaElement).readOnly).toBe(true)
  })
  it("downloads a .zpl file named for the kind and the day", async () => {
    const create = vi.fn(() => "blob:x"), revoke = vi.fn()
    Object.defineProperty(URL, "createObjectURL", { value: create, configurable: true })
    Object.defineProperty(URL, "revokeObjectURL", { value: revoke, configurable: true })
    const names: string[] = []
    const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (this: HTMLAnchorElement) { names.push(this.download) })
    await open()
    fireEvent.click(screen.getByLabelText("Choose LP0000000001")); fireEvent.click(screen.getByRole("button", { name: "Print chosen again" }))
    await screen.findByText("2 labels ready")
    fireEvent.click(screen.getByText("Download .zpl"))
    expect(names).toEqual([`labels-plates-${new Date().toLocaleDateString("en-CA")}.zpl`])
    expect(create).toHaveBeenCalledTimes(1); expect(revoke).toHaveBeenCalledWith("blob:x")
    click.mockRestore()
  })
  it("hides issue and void without the rights", async () => {
    allowed = p => p === "WAREHOUSING_READ"
    await open()
    expect(screen.queryByRole("button", { name: "Issue new plates" })).toBeNull()
    expect(screen.queryByText("Void")).toBeNull()
    expect(screen.getByRole("button", { name: "Print chosen again" })).toBeTruthy()
  })
  it("receivers can issue but not void", async () => {
    allowed = p => p === "WAREHOUSING_RECEIVE"
    await open()
    expect(screen.getByRole("button", { name: "Issue new plates" })).toBeTruthy()
    expect(screen.queryByText("Void")).toBeNull()
  })
  it("copies the text", async () => {
    const writeText = vi.fn().mockResolvedValue(undefined)
    Object.defineProperty(navigator, "clipboard", { value: { writeText }, configurable: true })
    wrap(<WhseLabelsTab />)
    await screen.findByText("JHB · Joburg")
    fireEvent.change(document.getElementById("ll-wh")!, { target: { value: "W1" } })
    await screen.findByText("A-01")
    fireEvent.click(screen.getByLabelText(/A-01/)); fireEvent.click(screen.getByRole("button", { name: "Make labels" }))
    await screen.findByText("2 labels ready")
    fireEvent.click(screen.getByText("Copy text"))
    await waitFor(() => expect(writeText).toHaveBeenCalledWith("^XA^XZ\n^XA^XZ\n"))
    expect(await screen.findByText("Copied")).toBeTruthy()
  })
})

describe("wiring", () => {
  it("is on the warehousing page and menu, with the rights the server accepts", () => {
    const strip = (s: string) => s.replace(/\/\*[\s\S]*?\*\//g, "").replace(/\/\/[^\n]*/g, "")
    expect(readFileSync("src/pages/warehousing/WarehousingPage.tsx", "utf8")).toContain('case "labels":     return <WhseLabelsTab />')
    expect(readFileSync("src/navigation/moduleSections.ts", "utf8")).toContain("{ id: 'labels', label: 'Labels', icon: QrCode }")
    const perms = strip(readFileSync("src/pages/warehousing/whsePermissions.ts", "utf8"))
    expect(perms).toContain('WHSE_PLATE_ISSUE = ["WAREHOUSING_RECEIVE", ...WHSE_WORK]')
    expect(perms).toContain("WHSE_PLATE_VOID = [...WHSE_WORK]")
  })
})
