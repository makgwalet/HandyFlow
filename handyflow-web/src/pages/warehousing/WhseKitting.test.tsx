// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { readFileSync } from "node:fs"
import WhseKittingTab, { type Build, type Recipe } from "./WhseKittingTab"
import { buildPicks, kitsProblem, matchProblem, needed, picked, recipeProblem, type StockPosition } from "./kitting.logic"

const get = vi.fn(), post = vi.fn(), put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: (...a: unknown[]) => put(...a) } }))
let allowed: (p: string) => boolean = () => true
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true,
  usePermissions: (ps: string[], mode: "any" | "all" = "any") => (mode === "all" ? ps.every(allowed) : ps.some(allowed)) }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

const recipe = (o: Partial<Recipe> = {}): Recipe => ({ id: "R1", clientId: "C1", clientName: "Acme", kitItemId: "K1", kitSku: "GIFT-KIT", kitDescription: "Gift set", active: true,
  lines: [{ componentItemId: "A", sku: "MUG", description: "Mug", qtyPerKit: 2 }, { componentItemId: "B", sku: "TEA", description: "Tea", qtyPerKit: 1.5 }], ...o })
const build: Build = { id: "BU1", number: "KIT00001", recipeId: "R1", clientId: "C1", clientName: "Acme", kitItemId: "K1", kitSku: "GIFT-KIT", qtyKits: 4, kitLocationId: "L9", kitLocationCode: "K-01",
  notes: "rush", builtAt: "2026-12-23T10:00:00Z", lines: [{ componentItemId: "A", sku: "MUG", lotId: null, lotNumber: null, locationId: "L1", locationCode: "A-01", qtyUsed: 8 }] }

function serve(recipes: Recipe[], builds: Build[] = []) {
  get.mockImplementation(async (url: string) => {
    if (url.endsWith("/kitting/recipes")) return { data: recipes }
    if (url.endsWith("/kitting/builds")) return { data: builds }
    if (url.endsWith("/warehouses")) return { data: [{ id: "W1", code: "JHB", name: "Joburg", active: true }, { id: "W2", code: "CPT", name: "Cape Town", active: true }] }
    if (url.includes("/locations")) return { data: [{ id: "L1", code: "A-01", active: true }, { id: "L2", code: "A-02", active: true }, { id: "L9", code: "K-01", active: true }, { id: "X", code: "X-OFF", active: false }] }
    if (url.includes("/clients/C1/inventory")) return { data: [
      { itemId: "A", locationId: "L1", available: 10, status: "AVAILABLE", lotId: null }, { itemId: "A", locationId: "L2", available: 5, status: "QUARANTINE", lotId: null },
      { itemId: "B", locationId: "L1", available: 20, status: "AVAILABLE", lotId: "LT2" }, { itemId: "B", locationId: "L2", available: 9, status: "AVAILABLE", lotId: "LT1" },
      { itemId: "Z", locationId: "L1", available: 9, status: "AVAILABLE", lotId: null }, { itemId: "A", locationId: "L9", available: 0, status: "AVAILABLE", lotId: null }] }
    if (url.includes("/lots")) return { data: [{ id: "LT1", lotNumber: "BLK", blocked: true }, { id: "LT2", lotNumber: "OK-2", blocked: false }] }
    if (url.endsWith("/clients")) return { data: [{ id: "C1", tradingName: "Acme" }] }
    if (url.includes("/clients/C1/items")) return { data: [{ id: "K1", sku: "GIFT-KIT", description: "Gift set" }, { id: "A", sku: "MUG", description: "Mug" }, { id: "B", sku: "TEA", description: "Tea", lotTracked: true },
      { id: "S", sku: "SER", description: "Serial", serialTracked: true }, { id: "LK", sku: "LOTKIT", description: "Lot kit", lotTracked: true }] }
    return { data: [] }
  })
}
beforeEach(() => { get.mockReset(); post.mockReset(); put.mockReset(); post.mockResolvedValue({ data: {} }); put.mockResolvedValue({ data: {} }); allowed = () => true })
afterEach(cleanup)

const pos = (o: Partial<StockPosition> = {}): StockPosition => ({ key: "k", itemId: "A", sku: "MUG", lotId: null, lotNumber: null, locationId: "L1", locationCode: "A-01", available: 10, ...o })
const R = [{ componentItemId: "A", sku: "MUG", qtyPerKit: 2 }, { componentItemId: "B", sku: "TEA", qtyPerKit: 1.5 }]

describe("kitting logic", () => {
  it("checks the number of kits", () => {
    expect(kitsProblem("")).toMatch(/Enter how many/)
    expect(kitsProblem("0")).toMatch(/Enter how many/)
    expect(kitsProblem("abc")).toMatch(/Enter how many/)
    expect(kitsProblem("1.5")).toMatch(/whole/)
    expect(kitsProblem("100001")).toMatch(/At most/)
    expect(kitsProblem("100000")).toBeNull()
    expect(kitsProblem("3")).toBeNull()
  })
  it("works out what is needed and picked", () => {
    expect(needed(R, 4)).toEqual({ A: 8, B: 6 })
    expect(picked([{ componentItemId: "A", lotId: null, locationId: "x", qty: 3 }, { componentItemId: "A", lotId: null, locationId: "y", qty: 5.1 }])).toEqual({ A: 8.1 })
  })
  it("builds picks from typed quantities", () => {
    expect(buildPicks([pos()], { k: "5" }).picks).toEqual([{ componentItemId: "A", lotId: null, locationId: "L1", qty: 5 }])
    expect(buildPicks([pos()], { k: "10.001" }).problem).toMatch(/only 10 is available/)
    expect(buildPicks([pos()], { k: "x" }).problem).toMatch(/as a number/)
    expect(buildPicks([pos()], { k: "1.0005" }).problem).toMatch(/three decimals/)
    expect(buildPicks([pos()], { k: "0" }).picks).toEqual([])
    expect(buildPicks([pos()], {}).picks).toEqual([])
  })
  it("matches picks to the recipe exactly", () => {
    const p = (id: string, q: number) => ({ componentItemId: id, lotId: null, locationId: "x", qty: q })
    expect(matchProblem(R, 4, [p("A", 8), p("B", 6)])).toBeNull()
    expect(matchProblem(R, 4, [p("A", 7), p("B", 6)])).toMatch(/MUG: 8 needed, 7 picked/)
    expect(matchProblem(R, 4, [p("A", 9), p("B", 6)])).toMatch(/too much/)
    expect(matchProblem(R, 4, [p("A", 8)])).toMatch(/TEA: 6 needed, 0 picked/)
  })
  it("checks a recipe", () => {
    expect(recipeProblem("", [{ itemId: "A", qty: "1" }])).toMatch(/kit is sold as/)
    expect(recipeProblem("K", [{ itemId: "", qty: "" }])).toMatch(/at least one/)
    expect(recipeProblem("K", [{ itemId: "", qty: "2" }])).toMatch(/needs an item/)
    expect(recipeProblem("K", [{ itemId: "K", qty: "1" }])).toMatch(/itself/)
    expect(recipeProblem("K", [{ itemId: "A", qty: "1" }, { itemId: "A", qty: "2" }])).toMatch(/two lines/)
    expect(recipeProblem("K", [{ itemId: "A", qty: "" }])).toMatch(/quantity above zero/)
    expect(recipeProblem("K", [{ itemId: "A", qty: "0" }])).toMatch(/quantity above zero/)
    expect(recipeProblem("K", [{ itemId: "A", qty: "1.0001" }])).toMatch(/three decimals/)
    expect(recipeProblem("K", [{ itemId: "A", qty: "1,5" }])).toBeNull()
    expect(recipeProblem("K", Array.from({ length: 51 }, (_, i) => ({ itemId: `i${i}`, qty: "1" })))).toMatch(/at most 50/)
  })
})

describe("kitting tab", () => {
  it("lists recipes and builds, and shows what a build used", async () => {
    serve([recipe(), recipe({ id: "R2", kitSku: "OFF-KIT", active: false })], [build])
    wrap(<WhseKittingTab />)
    await screen.findAllByText(/2 × MUG, 1[.,]5 × TEA/)
        expect(screen.getAllByText("Build").length).toBe(1) // not for the switched-off recipe
    fireEvent.click(await screen.findByText("Used"))
    expect(screen.getByText(/8 × MUG from A-01/)).toBeTruthy()
    expect(screen.getByText("rush")).toBeTruthy()
  })
  it("switches a recipe off", async () => {
    serve([recipe()])
    wrap(<WhseKittingTab />)
    fireEvent.click(await screen.findByText("Switch off"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/kitting/recipes/R1/active", { active: false }))
  })
  it("saves a recipe from usable items only", async () => {
    serve([])
    wrap(<WhseKittingTab />)
    fireEvent.click(await screen.findByText("New recipe"))
    await screen.findByText("Acme"); fireEvent.change(screen.getByLabelText("Client"), { target: { value: "C1" } })
    await screen.findByText("GIFT-KIT · Gift set", { selector: "#kr-kit option" })
    expect(screen.queryByText("SER · Serial", { selector: "#kr-kit option" })).toBeNull()
    expect(screen.queryByText("LOTKIT · Lot kit", { selector: "#kr-kit option" })).toBeNull()
    fireEvent.change(screen.getByLabelText("Kit item (what is sold)"), { target: { value: "K1" } })
    expect(screen.queryByText("SER · Serial", { selector: "[aria-label='Component 1'] option" })).toBeNull()
    expect(screen.queryByText("GIFT-KIT · Gift set", { selector: "[aria-label='Component 1'] option" })).toBeNull()
    expect((screen.getByText("Save recipe") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Component 1"), { target: { value: "A" } })
    fireEvent.change(screen.getByLabelText("Quantity 1"), { target: { value: "2" } })
    fireEvent.click(screen.getByText("Save recipe"))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/warehousing/kitting/recipes", { clientId: "C1", kitItemId: "K1", lines: [{ componentItemId: "A", qtyPerKit: 2 }] }))
  })
  it("builds kits only when the picks match the recipe exactly", async () => {
    serve([recipe()])
    wrap(<WhseKittingTab />)
    fireEvent.click(await screen.findByText("Build", { selector: "button" }))
    fireEvent.change(await screen.findByLabelText("Kits to build"), { target: { value: "4" } })
    await screen.findByText("JHB · Joburg")
    expect(screen.getByText("Build kits").getAttribute("title")).toBe("Choose the warehouse.")
    fireEvent.change(screen.getByLabelText("Warehouse"), { target: { value: "W1" } })
    expect(screen.getByText("Build kits").getAttribute("title")).toBe("Choose where the finished kits go.")
    await screen.findByText("K-01", { selector: "#kb-loc option" }); fireEvent.change(screen.getByLabelText("Finished kits go to"), { target: { value: "L9" } })
    expect((screen.getByLabelText("Finished kits go to") as HTMLSelectElement).value).toBe("L9")
    fireEvent.change(screen.getByLabelText("Warehouse"), { target: { value: "W2" } })
    await waitFor(() => expect(screen.getByLabelText("Finished kits go to").querySelectorAll("option").length).toBeGreaterThan(1))
    expect((screen.getByLabelText("Finished kits go to") as HTMLSelectElement).value).toBe("")
    fireEvent.change(screen.getByLabelText("Warehouse"), { target: { value: "W1" } })
    await screen.findByText("K-01", { selector: "#kb-loc option" }); fireEvent.change(screen.getByLabelText("Finished kits go to"), { target: { value: "L9" } })
    const mug = await screen.findByLabelText("Use MUG from A-01")
    expect(screen.queryByLabelText("Use MUG from A-02")).toBeNull() // quarantine
    expect(screen.queryByLabelText(/Use TEA from A-02/)).toBeNull() // blocked lot
    expect(screen.queryByLabelText(/Use Z/)).toBeNull() // not in the recipe
    expect(screen.queryByLabelText("Use MUG from K-01")).toBeNull() // nothing available there
    expect(screen.getByText("8 needed · 0 picked", { exact: false })).toBeTruthy()
    fireEvent.change(mug, { target: { value: "7" } })
    fireEvent.change(screen.getByLabelText("Use TEA from A-01"), { target: { value: "6" } })
    expect((screen.getByText("Build kits") as HTMLButtonElement).disabled).toBe(true) // 7 of 8 mugs
    fireEvent.change(mug, { target: { value: "8" } })
    fireEvent.click(screen.getByText("Build kits"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/kitting/builds", { recipeId: "R1", kits: 4, kitLocationId: "L9", notes: null,
      picks: [{ componentItemId: "A", lotId: null, locationId: "L1", qty: 8 }, { componentItemId: "B", lotId: "LT2", locationId: "L1", qty: 6 }] }))
  })
  it("hides actions from people without the rights", async () => {
    allowed = p => p === "WAREHOUSING_READ"
    serve([recipe()], [build])
    wrap(<WhseKittingTab />)
    await screen.findByText(/2 × MUG, 1[.,]5 × TEA/)
    expect(screen.queryByText("New recipe")).toBeNull()
    expect(screen.queryByText("Switch off")).toBeNull()
    expect(screen.queryByText("Build", { selector: "button" })).toBeNull()
  })
  it("lets a floor worker build but not change recipes", async () => {
    allowed = p => p === "WAREHOUSING_PICK_PACK"
    serve([recipe()])
    wrap(<WhseKittingTab />)
    await screen.findByText("Build", { selector: "button" })
    expect(screen.queryByText("New recipe")).toBeNull()
    expect(screen.queryByText("Switch off")).toBeNull()
  })
})

describe("wiring", () => {
  const src = (p: string) => readFileSync(`src/${p}`, "utf8")
  it("is on the page and menu, with the right lists", () => {
    expect(src("pages/warehousing/WarehousingPage.tsx")).toMatch(/case "kitting":\s+return <WhseKittingTab \/>/)
    expect(src("navigation/moduleSections.ts")).toMatch(/id: 'kitting', label: 'Kitting'/)
    const perms = src("pages/warehousing/whsePermissions.ts")
    expect(perms).toContain("WHSE_KIT_RECIPE = [...WHSE_WORK]")
    expect(perms).toContain('WHSE_KIT_BUILD = ["WAREHOUSING_PICK_PACK", ...WHSE_WORK]')
    const tab = src("pages/warehousing/WhseKittingTab.tsx")
    expect(tab).toContain("canBuild && r.active")
    expect(tab).toContain('qc.invalidateQueries({ queryKey: ["whse-client-inventory"] })')
  })
})
