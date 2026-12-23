// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { readFileSync } from "node:fs"
import WhseKittingTab, { type Build, type Unbuild } from "./WhseKittingTab"
import { shareOf, unbuildProblem, unkitsProblem, usedGroups } from "./kitting.logic"

const get = vi.fn(), post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: vi.fn() } }))
let allowed: (p: string) => boolean = () => true
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true,
  usePermissions: (ps: string[], mode: "any" | "all" = "any") => (mode === "all" ? ps.every(allowed) : ps.some(allowed)) }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

const build = (o: Partial<Build> = {}): Build => ({ id: "BU1", number: "KIT00001", recipeId: "R1", clientId: "C1", clientName: "Acme", kitItemId: "K1", kitSku: "GIFT-KIT", qtyKits: 4, kitLocationId: "L9",
  kitLocationCode: "K-01", notes: null, builtAt: "2026-12-23T10:00:00Z", qtyUnbuilt: 0,
  lines: [{ componentItemId: "A", sku: "MUG", lotId: null, lotNumber: null, locationId: "L1", locationCode: "A-01", qtyUsed: 5 }, { componentItemId: "A", sku: "MUG", lotId: null, lotNumber: null, locationId: "L2", locationCode: "A-02", qtyUsed: 3 },
    { componentItemId: "B", sku: "TEA", lotId: "LT2", lotNumber: "OK-2", locationId: "L1", locationCode: "A-01", qtyUsed: 6 }], ...o })
const done: Unbuild = { id: "U1", number: "UKT00001", buildNumber: "KIT00001", kitSku: "GIFT-KIT", qtyKits: 1, fromLocationCode: "K-01", notes: null, doneAt: "2026-12-23T11:00:00Z",
  lines: [{ componentItemId: "A", sku: "MUG", lotNumber: null, locationCode: "A-01", qtyReturned: 2 }] }

function serve(builds: Build[], unbuilds: Unbuild[] = []) {
  get.mockImplementation(async (url: string) => {
    if (url.endsWith("/kitting/builds")) return { data: builds }
    if (url.endsWith("/kitting/unbuilds")) return { data: unbuilds }
    if (url.endsWith("/warehouses")) return { data: [{ id: "W1", code: "JHB", name: "Joburg", active: true }, { id: "W2", code: "CPT", name: "Cape Town", active: true }] }
    if (url.includes("/locations")) return { data: [{ id: "L1", code: "A-01", active: true }, { id: "L9", code: "K-01", active: true }, { id: "X", code: "X-OFF", active: false }] }
    return { data: [] }
  })
}
beforeEach(() => { get.mockReset(); post.mockReset(); post.mockResolvedValue({ data: {} }); allowed = () => true })
afterEach(cleanup)

describe("un-kit logic", () => {
  it("groups what a build used by component and lot", () => {
    const g = usedGroups(build().lines)
    expect(g.map(x => [x.sku, x.lotNumber, x.used])).toEqual([["MUG", null, 8], ["TEA", "OK-2", 6]])
    const two = usedGroups([{ componentItemId: "B", sku: "TEA", lotId: "LT1", lotNumber: "A-1", qtyUsed: 2 }, { componentItemId: "B", sku: "TEA", lotId: "LT2", lotNumber: "B-2", qtyUsed: 3 }])
    expect(two.map(x => [x.lotNumber, x.used])).toEqual([["A-1", 2], ["B-2", 3]])
  })
  it("works out the share that comes back, only when it divides evenly", () => {
    expect(shareOf(8, 4, 1)).toBe(2)
    expect(shareOf(6, 4, 1)).toBe(1.5)
    expect(shareOf(8, 4, 4)).toBe(8)
    expect(shareOf(1, 3, 1)).toBeNull()
    expect(shareOf(1, 3, 3)).toBe(1)
    expect(shareOf(0.003, 3, 1)).toBe(0.001)
    expect(shareOf(8, 0, 1)).toBeNull()
    expect(shareOf(8, 4, 0)).toBeNull()
  })
  it("checks the number of kits against what is left", () => {
    expect(unkitsProblem("2", 4, 2)).toBeNull()
    expect(unkitsProblem("3", 4, 2)).toMatch(/Only 2 kits/)
    expect(unkitsProblem("2", 4, 3)).toMatch(/Only 1 kit /)
    expect(unkitsProblem("1", 4, 4)).toMatch(/already been taken apart/)
    expect(unkitsProblem("1.5", 4, 0)).toMatch(/whole/)
    expect(unkitsProblem("0", 4, 0)).toMatch(/Enter how many/)
  })
  it("wants a place for every group and an even split", () => {
    const g = usedGroups(build().lines)
    expect(unbuildProblem(g, {}, 4, 1)).toMatch(/Choose where MUG/)
    expect(unbuildProblem(g, { [g[0].key]: "L1" }, 4, 1)).toMatch(/Choose where TEA \(lot OK-2\)/)
    expect(unbuildProblem(g, { [g[0].key]: "L1", [g[1].key]: "L1" }, 4, 1)).toBeNull()
    expect(unbuildProblem(g, { [g[0].key]: "L1", [g[1].key]: "L1" }, 3, 1)).toMatch(/not divide evenly/)
  })
})

describe("take apart screen", () => {
  it("shows how many are taken apart and lists the un-builds", async () => {
    serve([build({ qtyUnbuilt: 1 })], [done])
    wrap(<WhseKittingTab />)
    expect(await screen.findByText("UKT00001")).toBeTruthy()
    expect(screen.getByText(/2 × MUG to A-01/)).toBeTruthy()
    expect(screen.getByText("Taken apart", { selector: "th" })).toBeTruthy()
    const row = screen.getAllByText("KIT00001")[0].closest("tr")!
    expect(row.textContent).toMatch(/GIFT-KIT.*Acme.*41K-01/)
  })
  it("takes a build apart, each component to its own place", async () => {
    serve([build()])
    wrap(<WhseKittingTab />)
    fireEvent.click(await screen.findByText("Take apart"))
    const kitsBox = await screen.findByLabelText("Kits to take apart") as HTMLInputElement
    expect(kitsBox.value).toBe("4")
    fireEvent.change(kitsBox, { target: { value: "1" } })
    await screen.findByText("JHB · Joburg")
    expect((screen.getByText("Take apart", { selector: "button[title]" }) as HTMLButtonElement).title).toBe("Choose the warehouse.")
    fireEvent.change(screen.getByLabelText("Warehouse"), { target: { value: "W1" } })
    await screen.findAllByText("K-01", { selector: "#ub-from option" })
    expect(screen.queryByText("X-OFF")).toBeNull()
    expect((screen.getByText("Take apart", { selector: "button[title]" }) as HTMLButtonElement).title).toBe("Choose where the kits are taken from.")
    fireEvent.change(screen.getByLabelText("Kits are taken from"), { target: { value: "L9" } })
    expect(screen.getByText("2")).toBeTruthy() // 8 mugs over 4 kits, 1 kit
    expect(screen.getByText("1,5", { exact: false })).toBeTruthy() // 6 tea over 4 kits
    fireEvent.change(screen.getByLabelText("Return MUG to"), { target: { value: "L1" } })
    expect((screen.getByText("Take apart", { selector: "button[title]" }) as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Return TEA lot OK-2 to"), { target: { value: "L1" } })
    fireEvent.change(screen.getByLabelText("Notes (optional)"), { target: { value: "damaged box" } })
    fireEvent.click(screen.getByText("Take apart", { selector: "button:not([title='']):not([style*=none])" }) ?? screen.getAllByText("Take apart").pop()!)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/kitting/builds/BU1/unbuild", { kits: 1, fromLocationId: "L9", notes: "damaged box",
      returns: [{ componentItemId: "A", lotId: null, locationId: "L1" }, { componentItemId: "B", lotId: "LT2", locationId: "L1" }] }))
  })
  it("starts again when the warehouse changes, and offers the rest of a part-done build", async () => {
    serve([build({ qtyUnbuilt: 1 })])
    wrap(<WhseKittingTab />)
    fireEvent.click(await screen.findByText("Take apart"))
    expect(((await screen.findByLabelText("Kits to take apart")) as HTMLInputElement).value).toBe("3")
    await screen.findByText("JHB · Joburg"); fireEvent.change(screen.getByLabelText("Warehouse"), { target: { value: "W1" } })
    await screen.findAllByText("K-01", { selector: "#ub-from option" })
    fireEvent.change(screen.getByLabelText("Kits are taken from"), { target: { value: "L9" } })
    fireEvent.change(screen.getByLabelText("Return MUG to"), { target: { value: "L1" } })
    fireEvent.change(screen.getByLabelText("Warehouse"), { target: { value: "W2" } })
    await waitFor(() => expect(screen.getByLabelText("Kits are taken from").querySelectorAll("option").length).toBeGreaterThan(1))
    expect((screen.getByLabelText("Kits are taken from") as HTMLSelectElement).value).toBe("")
    expect((screen.getByLabelText("Return MUG to") as HTMLSelectElement).value).toBe("")
  })
  it("refuses a split that does not divide evenly", async () => {
    serve([build({ qtyKits: 3, lines: [{ componentItemId: "A", sku: "MUG", lotId: null, lotNumber: null, locationId: "L1", locationCode: "A-01", qtyUsed: 1 }] })])
    wrap(<WhseKittingTab />)
    fireEvent.click(await screen.findByText("Take apart"))
    fireEvent.change(await screen.findByLabelText("Kits to take apart"), { target: { value: "1" } })
    await screen.findByText("JHB · Joburg"); fireEvent.change(screen.getByLabelText("Warehouse"), { target: { value: "W1" } })
    await screen.findAllByText("K-01", { selector: "#ub-from option" })
    fireEvent.change(screen.getByLabelText("Kits are taken from"), { target: { value: "L9" } })
    fireEvent.change(screen.getByLabelText("Return MUG to"), { target: { value: "L1" } })
    const btn = screen.getAllByText("Take apart").pop() as HTMLButtonElement
    expect(btn.disabled).toBe(true)
    expect(btn.title).toMatch(/not divide evenly/)
  })
  it("offers nothing once every kit is taken apart, or to people without the right", async () => {
    serve([build({ qtyUnbuilt: 4 })])
    wrap(<WhseKittingTab />)
    await screen.findByText("KIT00001")
    expect(screen.queryByText("Take apart", { selector: "button" })).toBeNull()
    cleanup(); allowed = p => p === "WAREHOUSING_PICK_PACK"
    serve([build()])
    wrap(<WhseKittingTab />)
    await screen.findByText("KIT00001")
    expect(screen.queryByText("Take apart", { selector: "button" })).toBeNull()
  })
})

describe("wiring", () => {
  it("uses the supervisor-only list and refreshes the lists", () => {
    expect(readFileSync("src/pages/warehousing/whsePermissions.ts", "utf8")).toContain("WHSE_KIT_UNBUILD = [...WHSE_WORK]")
    const tab = readFileSync("src/pages/warehousing/WhseKittingTab.tsx", "utf8")
    expect(tab).toContain("canUnbuild && (b.qtyUnbuilt ?? 0) < b.qtyKits")
    expect(tab).toContain('qc.invalidateQueries({ queryKey: ["whse-kit-unbuilds"] })')
    expect(tab).toContain("/kitting/builds/${build.id}/unbuild")
  })
})
