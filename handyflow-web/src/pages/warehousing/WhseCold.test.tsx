// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { readFileSync } from "node:fs"
import WhseColdTab, { type Limits, type Reading } from "./WhseColdTab"
import { fmtTemp, isExcursion, limitsProblem, limitsText, parseTemp, readAtIso, readingProblem } from "./cold.logic"

const get = vi.fn(), post = vi.fn(), put = vi.fn(), del = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: (...a: unknown[]) => put(...a), delete: (...a: unknown[]) => del(...a) } }))
let allowed: (p: string) => boolean = () => true
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true,
  usePermissions: (ps: string[], mode: "any" | "all" = "any") => (mode === "all" ? ps.every(allowed) : ps.some(allowed)) }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

const rd = (o: Partial<Reading> = {}): Reading => ({ id: "R1", locationId: "L1", locationCode: "C-01", warehouseCode: "CLD", readingC: 9.5, readAt: "2026-12-23T10:15:00Z", note: null,
  minC: 2, maxC: 8, result: "HIGH", recordedAt: "2026-12-23T10:16:00Z", ackAt: null, ackNote: null, ...o })
const lim = (o: Partial<Limits> = {}): Limits => ({ locationId: "L1", locationCode: "C-01", warehouseCode: "CLD", minC: 2, maxC: 8, updatedAt: "2026-12-20T08:00:00Z", ...o })

function serve(readings: Reading[] = [rd()], limits: Limits[] = [lim()]) {
  get.mockImplementation(async (url: string) => {
    if (url.endsWith("/warehouses")) return { data: [{ id: "W1", code: "CLD", name: "Cold store", active: true }, { id: "W2", code: "OLD", name: "Closed", active: false }] }
    if (url.includes("/locations?")) return { data: [{ id: "L1", code: "C-01", zone: "Chill", active: true }, { id: "L2", code: "C-02", active: true }, { id: "L3", code: "X-OFF", active: false }] }
    if (url.includes("/temperature/readings")) return { data: readings }
    if (url.includes("/temperature/limits")) return { data: limits }
    return { data: [] }
  })
}
beforeEach(() => { get.mockReset(); post.mockReset(); put.mockReset(); del.mockReset(); allowed = () => true; serve()
  post.mockResolvedValue({ data: {} }); put.mockResolvedValue({ data: {} }); del.mockResolvedValue({ data: {} }) })
afterEach(cleanup)

const pickLocation = async (prefix: string, value: string) => {
  await screen.findByText("CLD · Cold store")
  fireEvent.change(document.getElementById(`${prefix}-wh`)!, { target: { value: "W1" } })
  await screen.findByText("C-02")
  fireEvent.change(document.getElementById(`${prefix}-loc`)!, { target: { value } })
}

describe("cold logic", () => {
  it("reads and writes temperatures", () => {
    expect(parseTemp("-18,5")).toBe(-18.5); expect(parseTemp(" 4.0 ")).toBe(4); expect(parseTemp("")).toBeNull(); expect(parseTemp("abc")).toBeNull(); expect(parseTemp("1,2,3")).toBeNull()
    expect(fmtTemp(9.5)).toBe("9,5 °C"); expect(fmtTemp(-18)).toBe("-18,0 °C")
    expect(limitsText(2, 8)).toBe("2,0 °C to 8,0 °C"); expect(limitsText(-25, null)).toBe("at least -25,0 °C"); expect(limitsText(null, 8)).toBe("at most 8,0 °C"); expect(limitsText(null, null)).toBe("no limits")
    expect(isExcursion("LOW")).toBe(true); expect(isExcursion("HIGH")).toBe(true); expect(isExcursion("OK")).toBe(false); expect(isExcursion("UNCHECKED")).toBe(false)
    expect(readAtIso("")).toBeUndefined(); expect(readAtIso("nonsense")).toBeUndefined(); expect(readAtIso("2026-12-23T14:30")).toBe(new Date("2026-12-23T14:30").toISOString())
  })
  it("checks a reading", () => {
    expect(readingProblem("", "5")).toMatch(/location/); expect(readingProblem("L1", "")).toMatch(/must be a number/); expect(readingProblem("L1", "x")).toMatch(/must be a number/)
    expect(readingProblem("L1", "61")).toMatch(/between -80 and 60/); expect(readingProblem("L1", "-81")).toMatch(/between -80 and 60/)
    expect(readingProblem("L1", "60")).toBeNull(); expect(readingProblem("L1", "-80")).toBeNull(); expect(readingProblem("L1", "4,55")).toMatch(/one decimal/); expect(readingProblem("L1", "4,5")).toBeNull()
  })
  it("checks limits", () => {
    expect(limitsProblem("", "2", "8")).toMatch(/location/); expect(limitsProblem("L1", "", "")).toMatch(/lowest limit, a highest limit/)
    expect(limitsProblem("L1", "2", "")).toBeNull(); expect(limitsProblem("L1", "", "8")).toBeNull(); expect(limitsProblem("L1", "2", "8")).toBeNull()
    expect(limitsProblem("L1", "8", "2")).toMatch(/below the highest/); expect(limitsProblem("L1", "5", "5")).toMatch(/below the highest/)
    expect(limitsProblem("L1", "x", "8")).toMatch(/lowest limit must be a number/); expect(limitsProblem("L1", "2", "x")).toMatch(/highest limit must be a number/)
    expect(limitsProblem("L1", "-81", "8")).toMatch(/lowest limit must be between/); expect(limitsProblem("L1", "2", "61")).toMatch(/highest limit must be between/)
  })
})

describe("readings", () => {
  it("shows open excursions by default with the limits they were checked against", async () => {
    wrap(<WhseColdTab />)
    await screen.findByText("9,5 °C")
    expect(get).toHaveBeenCalledWith("/api/v1/warehousing/temperature/readings?openOnly=true")
    expect(screen.getByText("Too warm")).toBeTruthy()
    expect(screen.getByText("2,0 °C to 8,0 °C")).toBeTruthy()
    expect(screen.getByText("CLD · C-01")).toBeTruthy()
    expect(screen.getByText("Acknowledge")).toBeTruthy()
  })
  it("switches the filter and words the empty state", async () => {
    serve([])
    wrap(<WhseColdTab />)
    expect(await screen.findByText("No open excursions.")).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Show"), { target: { value: "excursions" } })
    await waitFor(() => expect(get).toHaveBeenCalledWith("/api/v1/warehousing/temperature/readings?excursionsOnly=true"))
    fireEvent.change(screen.getByLabelText("Show"), { target: { value: "all" } })
    await waitFor(() => expect(get).toHaveBeenCalledWith("/api/v1/warehousing/temperature/readings"))
    expect(await screen.findByText("No readings yet.")).toBeTruthy()
  })
  it("shows every kind of result, and no Acknowledge on an acknowledged or fine reading", async () => {
    serve([rd({ id: "A", result: "OK", readingC: 5 }), rd({ id: "B", result: "UNCHECKED", readingC: 20, minC: null, maxC: null }), rd({ id: "C", result: "LOW", readingC: 1 }),
      rd({ id: "D", ackAt: "2026-12-23T11:00:00Z", ackNote: "Moved to fridge 2", readingC: 9 })])
    wrap(<WhseColdTab />)
    await screen.findByText("In range")
    expect(screen.getByText("No limits")).toBeTruthy(); expect(screen.getAllByText("no limits").length).toBe(1)
    expect(screen.getByText("Too cold")).toBeTruthy()
    expect(screen.getByText(/Moved to fridge 2/)).toBeTruthy()
    expect(screen.getAllByText("Acknowledge").length).toBe(1) // only the open "Too cold" one
  })
  it("acknowledges with a note", async () => {
    wrap(<WhseColdTab />)
    fireEvent.click(await screen.findByText("Acknowledge"))
    const go = screen.getAllByRole("button", { name: "Acknowledge" }).at(-1) as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason *"), { target: { value: "  Moved stock to fridge 2 " } })
    fireEvent.click(go)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/temperature/readings/R1/acknowledge", { note: "Moved stock to fridge 2" }))
    await waitFor(() => expect(screen.queryByLabelText("Reason *")).toBeNull())
    await waitFor(() => expect(get.mock.calls.filter(c => String(c[0]).includes("/temperature/readings")).length).toBeGreaterThan(1))
  })
  it("hides Acknowledge without the right", async () => {
    allowed = p => p === "WAREHOUSING_READ"
    wrap(<WhseColdTab />)
    await screen.findByText("9,5 °C")
    expect(screen.queryByText("Acknowledge")).toBeNull()
    expect(screen.queryByText("Type in a reading")).toBeNull()
  })
  it("shows the server's refusal when acknowledging", async () => {
    post.mockRejectedValue({ response: { data: { message: "This reading has already been acknowledged." } } })
    wrap(<WhseColdTab />)
    fireEvent.click(await screen.findByText("Acknowledge"))
    fireEvent.change(screen.getByLabelText("Reason *"), { target: { value: "Moved stock" } })
    fireEvent.click(screen.getAllByRole("button", { name: "Acknowledge" }).at(-1)!)
    expect(await screen.findByText(/already been acknowledged/)).toBeTruthy()
  })
})

describe("typing in a reading", () => {
  it("sends the location, the temperature and the time", async () => {
    wrap(<WhseColdTab />)
    await screen.findByText("Type in a reading")
    const save = screen.getByRole("button", { name: "Save reading" }) as HTMLButtonElement
    expect(save.disabled).toBe(true); expect(save.title).toMatch(/location/)
    await screen.findByText("CLD · Cold store")
    expect(screen.queryByText("OLD · Closed")).toBeNull()
    await pickLocation("cr", "L1")
    expect(screen.queryByText("X-OFF")).toBeNull()
    expect(save.title).toMatch(/must be a number/)
    fireEvent.change(screen.getByLabelText("Temperature (°C)"), { target: { value: "4,5" } })
    fireEvent.change(screen.getByLabelText("Taken at (blank = now)"), { target: { value: "2026-12-23T14:30" } })
    fireEvent.change(screen.getByLabelText("Note (optional)"), { target: { value: "  door was open " } })
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/temperature/readings",
      { locationId: "L1", readingC: 4.5, readAt: new Date("2026-12-23T14:30").toISOString(), note: "door was open" }))
    await waitFor(() => expect((screen.getByLabelText("Temperature (°C)") as HTMLInputElement).value).toBe(""))
    expect((screen.getByLabelText("Taken at (blank = now)") as HTMLInputElement).value).toBe("")
    expect((screen.getByLabelText("Note (optional)") as HTMLInputElement).value).toBe("")
    await waitFor(() => expect(get.mock.calls.filter(c => String(c[0]).includes("/temperature/readings")).length).toBeGreaterThan(1))
  })
  it("sends no time and no note when they are blank, and refuses a bad number", async () => {
    wrap(<WhseColdTab />)
    await screen.findByText("Type in a reading")
    await pickLocation("cr", "L2")
    fireEvent.change(screen.getByLabelText("Temperature (°C)"), { target: { value: "99" } })
    expect((screen.getByRole("button", { name: "Save reading" }) as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Temperature (°C)"), { target: { value: "-18" } })
    fireEvent.click(screen.getByRole("button", { name: "Save reading" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/warehousing/temperature/readings", { locationId: "L2", readingC: -18, readAt: undefined, note: null }))
  })
  it("clears the location when the warehouse changes", async () => {
    wrap(<WhseColdTab />)
    await screen.findByText("Type in a reading")
    await pickLocation("cr", "L1")
    fireEvent.change(document.getElementById("cr-wh")!, { target: { value: "" } })
    fireEvent.change(screen.getByLabelText("Temperature (°C)"), { target: { value: "4" } })
    expect((screen.getByRole("button", { name: "Save reading" }) as HTMLButtonElement).title).toMatch(/location/)
  })
  it("shows the server's refusal", async () => {
    post.mockRejectedValue({ response: { data: { message: "The time of the reading cannot be in the future." } } })
    wrap(<WhseColdTab />)
    await screen.findByText("Type in a reading")
    await pickLocation("cr", "L1")
    fireEvent.change(screen.getByLabelText("Temperature (°C)"), { target: { value: "4" } })
    fireEvent.click(screen.getByRole("button", { name: "Save reading" }))
    expect(await screen.findByText(/cannot be in the future/)).toBeTruthy()
  })
  it("is offered to receivers, dispatchers and pickers, not to read-only users", async () => {
    for (const right of ["WAREHOUSING_RECEIVE", "WAREHOUSING_DISPATCH", "WAREHOUSING_PICK_PACK"]) {
      allowed = p => p === right
      wrap(<WhseColdTab />)
      expect(await screen.findByText("Type in a reading")).toBeTruthy()
      cleanup()
    }
    allowed = p => p === "WAREHOUSING_READ"
    wrap(<WhseColdTab />)
    await screen.findByText("9,5 °C")
    expect(screen.queryByText("Type in a reading")).toBeNull()
  })
})

describe("limits", () => {
  const open = async () => { wrap(<WhseColdTab />); fireEvent.click(screen.getByRole("tab", { name: "Limits" })); await screen.findByText("Set a location's limits") }
  it("lists limits", async () => {
    await open()
    expect(await screen.findByText("2,0 °C to 8,0 °C")).toBeTruthy()
    expect(screen.getByText("CLD · C-01")).toBeTruthy()
    expect(screen.getByText("2026-12-20")).toBeTruthy()
  })
  it("saves limits, one-sided as well", async () => {
    await open()
    const save = screen.getByRole("button", { name: "Save limits" }) as HTMLButtonElement
    expect(save.disabled).toBe(true); expect(save.title).toMatch(/location/)
    await pickLocation("cl", "L2")
    expect(save.title).toMatch(/lowest limit, a highest limit/)
    fireEvent.change(screen.getByLabelText("Lowest (°C)"), { target: { value: "-25" } })
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/warehousing/temperature/locations/L2/limits", { minC: -25, maxC: null }))
    await waitFor(() => expect((screen.getByLabelText("Lowest (°C)") as HTMLInputElement).value).toBe(""))
    await waitFor(() => expect(get.mock.calls.filter(c => String(c[0]).endsWith("/temperature/limits")).length).toBeGreaterThan(1))
    fireEvent.change(screen.getByLabelText("Highest (°C)"), { target: { value: "8,5" } })
    fireEvent.click(save)
    await waitFor(() => expect(put).toHaveBeenLastCalledWith("/api/v1/warehousing/temperature/locations/L2/limits", { minC: null, maxC: 8.5 }))
  })
  it("refuses limits the wrong way round", async () => {
    await open()
    await pickLocation("cl", "L2")
    fireEvent.change(screen.getByLabelText("Lowest (°C)"), { target: { value: "9" } })
    fireEvent.change(screen.getByLabelText("Highest (°C)"), { target: { value: "2" } })
    const save = screen.getByRole("button", { name: "Save limits" }) as HTMLButtonElement
    expect(save.disabled).toBe(true); expect(save.title).toMatch(/below the highest/)
  })
  it("removes limits and reloads", async () => {
    await open()
    const remove = await screen.findByLabelText("Remove limits at C-01")
    const before = get.mock.calls.filter(c => String(c[0]).endsWith("/temperature/limits")).length
    fireEvent.click(remove)
    await waitFor(() => expect(del).toHaveBeenCalledWith("/api/v1/warehousing/temperature/locations/L1/limits"))
    await waitFor(() => expect(get.mock.calls.filter(c => String(c[0]).endsWith("/temperature/limits")).length).toBeGreaterThan(before))
  })
  it("says so when there are none, and hides the controls without the right", async () => {
    serve([], [])
    allowed = p => p === "WAREHOUSING_READ"
    wrap(<WhseColdTab />)
    fireEvent.click(screen.getByRole("tab", { name: "Limits" }))
    expect(await screen.findByText(/No location has limits yet/)).toBeTruthy()
    expect(screen.queryByText("Set a location's limits")).toBeNull()
  })
  it("hides Remove without the right", async () => {
    allowed = p => p === "WAREHOUSING_READ"
    wrap(<WhseColdTab />)
    fireEvent.click(screen.getByRole("tab", { name: "Limits" }))
    await screen.findByText("2,0 °C to 8,0 °C")
    expect(screen.queryByLabelText("Remove limits at C-01")).toBeNull()
  })
  it("shows the server's refusal when saving", async () => {
    put.mockRejectedValue({ response: { data: { message: "Location was not found." } } })
    await open()
    await pickLocation("cl", "L2")
    fireEvent.change(screen.getByLabelText("Highest (°C)"), { target: { value: "8" } })
    fireEvent.click(screen.getByRole("button", { name: "Save limits" }))
    expect(await screen.findByText(/Location was not found/)).toBeTruthy()
  })
})

describe("wiring", () => {
  it("is on the page and menu, with the rights the server accepts", () => {
    const strip = (s: string) => s.replace(/\/\*[\s\S]*?\*\//g, "").replace(/\/\/[^\n]*/g, "")
    expect(readFileSync("src/pages/warehousing/WarehousingPage.tsx", "utf8")).toContain('case "cold":       return <WhseColdTab />')
    expect(readFileSync("src/navigation/moduleSections.ts", "utf8")).toContain("{ id: 'cold', label: 'Cold chain', icon: Thermometer }")
    const perms = strip(readFileSync("src/pages/warehousing/whsePermissions.ts", "utf8"))
    expect(perms).toContain('WHSE_COLD_RECORD = ["WAREHOUSING_RECEIVE", "WAREHOUSING_DISPATCH", "WAREHOUSING_PICK_PACK", ...WHSE_WORK]')
    expect(perms).toContain("WHSE_COLD_MANAGE = [...WHSE_WORK]")
  })
})
